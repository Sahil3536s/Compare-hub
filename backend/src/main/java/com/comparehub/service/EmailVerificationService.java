package com.comparehub.service;

import com.comparehub.exception.BadRequestException;
import com.comparehub.exception.ResourceNotFoundException;
import com.comparehub.model.EmailUnsubscribeToken;
import com.comparehub.model.EmailVerificationToken;
import com.comparehub.model.User;
import com.comparehub.notification.channel.EmailNotificationChannel;
import com.comparehub.repository.EmailUnsubscribeTokenRepository;
import com.comparehub.repository.EmailVerificationTokenRepository;
import com.comparehub.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Handles cryptographic single-use email verification tokens (stored only as SHA-256 hashes),
 * resend rate limiting, consent/verification enforcement, and email unsubscribe controls.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmailVerificationService {

    public static final long TOKEN_TTL_HOURS = 24L;
    public static final long RESEND_COOLDOWN_SECONDS = 60L;
    public static final int MAX_SENDS_PER_HOUR = 5;
    public static final long UNSUBSCRIBE_TOKEN_TTL_DAYS = 90L;
    private static final long UNSUBSCRIBE_SETTLED_RETENTION_DAYS = 30L;
    private static final int UNSUBSCRIBE_CLEANUP_BATCH_SIZE = 200;

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final EmailVerificationTokenRepository tokenRepository;
    private final EmailNotificationChannel emailNotificationChannel;

    private EmailUnsubscribeTokenRepository unsubscribeTokenRepository;

    @Autowired(required = false)
    public void setUnsubscribeTokenRepository(EmailUnsubscribeTokenRepository unsubscribeTokenRepository) {
        this.unsubscribeTokenRepository = unsubscribeTokenRepository;
    }

    @Value("${app.frontend.base-url:http://localhost:3000}")
    private String frontendBaseUrl = "http://localhost:3000";

    public record VerificationDispatchResult(
            boolean alreadyVerified,
            boolean tokenIssued,
            boolean emailDelivered,
            String status,
            String message,
            Instant expiresAt
    ) {}

    @Transactional
    public VerificationDispatchResult requestVerificationForUser(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));

        if (Boolean.TRUE.equals(user.getEmailVerified())) {
            return new VerificationDispatchResult(
                    true, false, false, "ALREADY_VERIFIED",
                    "Email address is already verified.", null);
        }

        Instant now = Instant.now();
        enforceResendRateLimit(user, now);

        String rawToken = generateRawToken();
        String tokenHash = sha256Hex(rawToken);
        Instant expiresAt = now.plus(Duration.ofHours(TOKEN_TTL_HOURS));

        // Invalidate previous unused tokens for this user
        List<EmailVerificationToken> activeTokens = tokenRepository.findByUserIdAndUsedAtIsNull(user.getId());
        for (EmailVerificationToken old : activeTokens) {
            old.setUsedAt(now);
        }
        if (!activeTokens.isEmpty()) {
            tokenRepository.saveAll(activeTokens);
        }

        tokenRepository.save(EmailVerificationToken.builder()
                .user(user)
                .tokenHash(tokenHash)
                .expiresAt(expiresAt)
                .createdAt(now)
                .build());

        updateRateLimitCounters(user, now);
        userRepository.save(user);

        String verificationLink = buildFrontendLink("/verify-email?token=" + rawToken);
        EmailNotificationChannel.DeliveryOutcome delivery =
                emailNotificationChannel.sendVerificationEmail(user.getEmail(), user.getName(), verificationLink);

        if (delivery.delivered()) {
            return new VerificationDispatchResult(
                    false, true, true, "VERIFICATION_SENT",
                    "Verification email sent. Please check your inbox.", expiresAt);
        }

        return new VerificationDispatchResult(
                false, true, false, "DELIVERY_UNAVAILABLE",
                "Verification token generated, but email delivery failed or SMTP is not configured: "
                        + delivery.errorMessage(),
                expiresAt);
    }

    /**
     * Public resend endpoint: never reveals whether the email exists in the system.
     */
    @Transactional
    public Map<String, Object> requestVerificationByEmail(String rawEmail) {
        String genericMessage = "If an unverified account exists for that email address, a verification request has been processed.";
        if (rawEmail == null || rawEmail.isBlank()) {
            return Map.of("status", "ACCEPTED", "message", genericMessage);
        }

        String normalized = rawEmail.trim().toLowerCase(Locale.ROOT);
        Optional<User> userOpt = userRepository.findByEmail(normalized);
        if (userOpt.isPresent() && !Boolean.TRUE.equals(userOpt.get().getEmailVerified())) {
            try {
                requestVerificationForUser(userOpt.get().getId());
            } catch (ResponseStatusException rateLimited) {
                // Suppress per-user 429 on public endpoint to prevent email existence enumeration.
                log.debug("Public verification resend suppressed due to per-user cooldown.");
            }
        }

        return Map.of("status", "ACCEPTED", "message", genericMessage);
    }

    /**
     * Read-only inspection for GET requests so link scanners/prefetchers never consume single-use tokens.
     */
    @Transactional(readOnly = true)
    public Map<String, Object> inspectVerificationToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return Map.of("valid", false, "requiresConfirmation", true, "message", "Verification token is required.");
        }
        String tokenHash = sha256Hex(rawToken.trim());
        Optional<EmailVerificationToken> tokenOpt = tokenRepository.findByTokenHash(tokenHash);
        Instant now = Instant.now();
        boolean valid = tokenOpt.isPresent() && !tokenOpt.get().isUsed() && !tokenOpt.get().isExpired(now);
        return Map.of(
                "valid", valid,
                "requiresConfirmation", true,
                "message", valid
                        ? "Confirmation via POST /api/auth/verify-email is required to verify your email."
                        : "Verification token is invalid, expired, or already used."
        );
    }

    @Transactional
    public Map<String, Object> verifyToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new BadRequestException("Verification token is required.");
        }

        String tokenHash = sha256Hex(rawToken.trim());
        EmailVerificationToken token = tokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new BadRequestException("Invalid or unrecognized verification token."));

        Instant now = Instant.now();
        if (token.isUsed()) {
            throw new BadRequestException("This verification token has already been used.");
        }
        if (token.isExpired(now)) {
            throw new BadRequestException("This verification token has expired. Please request a new one.");
        }

        token.setUsedAt(now);
        tokenRepository.save(token);

        User user = token.getUser();
        user.setEmailVerified(true);
        user.setEmailVerifiedAt(now);
        userRepository.save(user);

        return Map.of(
                "verified", true,
                "email", user.getEmail(),
                "emailVerifiedAt", now.toString(),
                "message", "Email address verified successfully."
        );
    }

    @Transactional
    public Map<String, Object> updatePreferences(
            Long userId,
            Boolean emailAlertsConsent,
            Boolean pushAlertsConsent
    ) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));

        if (Boolean.TRUE.equals(emailAlertsConsent) && !Boolean.TRUE.equals(user.getEmailVerified())) {
            throw new BadRequestException("Please verify your email address before enabling email price-drop alerts.");
        }

        if (emailAlertsConsent != null) {
            user.setEmailAlertsConsent(emailAlertsConsent);
        }
        if (pushAlertsConsent != null) {
            user.setPushAlertsConsent(pushAlertsConsent);
        }

        User saved = userRepository.save(user);
        return buildPreferenceSnapshot(saved);
    }

    @Transactional
    public Map<String, Object> unsubscribeUser(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));
        user.setEmailAlertsConsent(false);
        user.setPushAlertsConsent(false);
        User saved = userRepository.save(user);
        Map<String, Object> result = new LinkedHashMap<>(buildPreferenceSnapshot(saved));
        result.put("message", "Unsubscribed from price alert email and push notifications.");
        return result;
    }

    /**
     * Read-only inspection for GET unsubscribe URLs so automated email security scanners
     * cannot silently unsubscribe users by prefetching GET links.
     */
    @Transactional(readOnly = true)
    public Map<String, Object> inspectUnsubscribeToken(String rawUnsubscribeToken) {
        if (rawUnsubscribeToken == null || rawUnsubscribeToken.isBlank()) {
            return Map.of("valid", false, "requiresConfirmation", true, "message", "Unsubscribe token is required.");
        }
        String hash = sha256Hex(rawUnsubscribeToken.trim());
        Instant now = Instant.now();
        boolean valid = false;
        if (unsubscribeTokenRepository != null) {
            Optional<EmailUnsubscribeToken> tokenOpt = unsubscribeTokenRepository.findByTokenHash(hash);
            if (tokenOpt.isPresent()) {
                EmailUnsubscribeToken token = tokenOpt.get();
                valid = token.isActive(now) && token.getUser() != null;
            } else {
                valid = userRepository.findByUnsubscribeTokenHash(hash).isPresent();
            }
        } else {
            valid = userRepository.findByUnsubscribeTokenHash(hash).isPresent();
        }
        return Map.of(
                "valid", valid,
                "requiresConfirmation", true,
                "message", valid
                        ? "Confirm unsubscribe via POST /api/auth/unsubscribe."
                        : "Invalid or expired unsubscribe token."
        );
    }

    @Transactional
    public Map<String, Object> unsubscribeByToken(String rawUnsubscribeToken) {
        if (rawUnsubscribeToken == null || rawUnsubscribeToken.isBlank()) {
            throw new BadRequestException("Unsubscribe token is required.");
        }
        String hash = sha256Hex(rawUnsubscribeToken.trim());

        if (unsubscribeTokenRepository != null) {
            int updated = unsubscribeTokenRepository.consumeActiveToken(hash);
            if (updated == 1) {
                EmailUnsubscribeToken consumed = unsubscribeTokenRepository.findByTokenHash(hash)
                        .orElseThrow(() -> new BadRequestException("Invalid unsubscribe token."));
                User targetUser = consumed.getUser();
                if (targetUser == null) {
                    throw new BadRequestException("Invalid unsubscribe token.");
                }

                targetUser.setEmailAlertsConsent(false);
                targetUser.setPushAlertsConsent(false);
                if (hash.equals(targetUser.getUnsubscribeTokenHash())) {
                    targetUser.setUnsubscribeTokenHash(null);
                }
                userRepository.save(targetUser);

                return Map.of(
                        "unsubscribed", true,
                        "emailAlertsConsent", false,
                        "pushAlertsConsent", false,
                        "message", "You have been unsubscribed from CompareHub price alert emails."
                );
            }

            Optional<EmailUnsubscribeToken> existingOpt = unsubscribeTokenRepository.findByTokenHash(hash);
            if (existingOpt.isPresent()) {
                EmailUnsubscribeToken existing = existingOpt.get();
                if (EmailUnsubscribeToken.STATUS_USED.equals(existing.getStatus()) || existing.getUsedAt() != null) {
                    throw new BadRequestException("This unsubscribe link has already been used.");
                }
                if (EmailUnsubscribeToken.STATUS_REVOKED.equals(existing.getStatus()) || existing.getRevokedAt() != null) {
                    throw new BadRequestException("This unsubscribe link is no longer valid.");
                }
                throw new BadRequestException("This unsubscribe link has expired.");
            }
        }

        int legacyUpdated = userRepository.consumeLegacyUnsubscribeToken(hash);
        if (legacyUpdated != 1) {
            throw new BadRequestException("Invalid unsubscribe token.");
        }
        return Map.of(
                "unsubscribed", true,
                "emailAlertsConsent", false,
                "pushAlertsConsent", false,
                "message", "You have been unsubscribed from CompareHub price alert emails."
        );
    }

    public record PreparedUnsubscribeLink(String rawToken, String tokenHash, String url) {}

    /**
     * Prepares a single unsubscribe link and hash in memory.
     */
    public PreparedUnsubscribeLink prepareUnsubscribeLink() {
        String rawToken = generateRawToken();
        String tokenHash = sha256Hex(rawToken);
        String url = buildFrontendLink("/verify-email?unsubscribe=" + rawToken);
        return new PreparedUnsubscribeLink(rawToken, tokenHash, url);
    }

    /**
     * Persists a new ACTIVE multi-token unsubscribe record BEFORE SMTP dispatch without
     * invalidating previously delivered tokens for the user.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public PreparedUnsubscribeLink persistUnsubscribeLinkBeforeSend(User user) {
        if (user == null) {
            throw new IllegalArgumentException("User is required to persist unsubscribe token");
        }
        PreparedUnsubscribeLink prepared = prepareUnsubscribeLink();
        if (unsubscribeTokenRepository != null) {
            Instant now = Instant.now();
            EmailUnsubscribeToken entity = EmailUnsubscribeToken.builder()
                    .user(user)
                    .tokenHash(prepared.tokenHash())
                    .status(EmailUnsubscribeToken.STATUS_ACTIVE)
                    .createdAt(now)
                    .expiresAt(now.plus(UNSUBSCRIBE_TOKEN_TTL_DAYS, ChronoUnit.DAYS))
                    .build();
            unsubscribeTokenRepository.save(entity);
        } else {
            user.setUnsubscribeTokenHash(prepared.tokenHash());
            userRepository.save(user);
        }
        return prepared;
    }

    /**
     * Revokes ONLY the newly created token when SMTP delivery fails or throws,
     * leaving previously delivered active unsubscribe links valid.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void revokePreparedUnsubscribeToken(String tokenHash) {
        if (tokenHash == null || tokenHash.isBlank() || unsubscribeTokenRepository == null) {
            return;
        }
        unsubscribeTokenRepository.findByTokenHash(tokenHash).ifPresent(token -> {
            if (EmailUnsubscribeToken.STATUS_ACTIVE.equals(token.getStatus())) {
                token.setStatus(EmailUnsubscribeToken.STATUS_REVOKED);
                token.setRevokedAt(Instant.now());
                unsubscribeTokenRepository.save(token);
            }
        });
    }

    @Transactional
    public void commitUnsubscribeTokenHash(User user, String tokenHash) {
        if (user == null || tokenHash == null || tokenHash.isBlank()) {
            return;
        }
        if (unsubscribeTokenRepository != null) {
            if (unsubscribeTokenRepository.findByTokenHash(tokenHash).isEmpty()) {
                Instant now = Instant.now();
                unsubscribeTokenRepository.save(EmailUnsubscribeToken.builder()
                        .user(user)
                        .tokenHash(tokenHash)
                        .status(EmailUnsubscribeToken.STATUS_ACTIVE)
                        .createdAt(now)
                        .expiresAt(now.plus(UNSUBSCRIBE_TOKEN_TTL_DAYS, ChronoUnit.DAYS))
                        .build());
            }
        } else {
            user.setUnsubscribeTokenHash(tokenHash);
            userRepository.save(user);
        }
    }

    @Transactional
    public String issueFreshUnsubscribeLink(User user) {
        return persistUnsubscribeLinkBeforeSend(user).url();
    }

    @Scheduled(fixedDelayString = "${app.security.unsubscribe-cleanup-ms:21600000}")
    @Transactional
    public int cleanupExpiredAndSettledUnsubscribeTokens() {
        if (unsubscribeTokenRepository == null) {
            return 0;
        }
        Instant now = Instant.now();
        Instant settledCutoff = now.minus(UNSUBSCRIBE_SETTLED_RETENTION_DAYS, ChronoUnit.DAYS);
        return unsubscribeTokenRepository.deleteExpiredOrSettledBatch(
                now, settledCutoff, UNSUBSCRIBE_CLEANUP_BATCH_SIZE);
    }

    public static String sha256Hex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16));
                hex.append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    private static String generateRawToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private void enforceResendRateLimit(User user, Instant now) {
        if (user.getLastVerificationSentAt() != null) {
            long secondsSinceLast = Duration.between(user.getLastVerificationSentAt(), now).getSeconds();
            if (secondsSinceLast < RESEND_COOLDOWN_SECONDS) {
                throw new ResponseStatusException(
                        HttpStatus.TOO_MANY_REQUESTS,
                        "Please wait before requesting another verification email."
                );
            }
        }

        Instant windowStart = user.getVerificationWindowStart();
        int count = user.getVerificationSendCountHour() != null ? user.getVerificationSendCountHour() : 0;
        if (windowStart != null && Duration.between(windowStart, now).toMinutes() < 60 && count >= MAX_SENDS_PER_HOUR) {
            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "Hourly email verification request limit reached. Please try again later."
            );
        }
    }

    private void updateRateLimitCounters(User user, Instant now) {
        Instant windowStart = user.getVerificationWindowStart();
        if (windowStart == null || Duration.between(windowStart, now).toMinutes() >= 60) {
            user.setVerificationWindowStart(now);
            user.setVerificationSendCountHour(1);
        } else {
            int count = user.getVerificationSendCountHour() != null ? user.getVerificationSendCountHour() : 0;
            user.setVerificationSendCountHour(count + 1);
        }
        user.setLastVerificationSentAt(now);
    }

    private String buildFrontendLink(String path) {
        String candidate = (frontendBaseUrl != null && !frontendBaseUrl.isBlank())
                ? frontendBaseUrl.trim().replaceAll("/+$", "")
                : "http://localhost:3000";
        String lower = candidate.toLowerCase(Locale.ROOT);
        String base = (lower.startsWith("https://") || lower.startsWith("http://"))
                ? candidate
                : "http://localhost:3000";
        return base + path;
    }

    private Map<String, Object> buildPreferenceSnapshot(User user) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("userId", user.getId());
        map.put("email", user.getEmail());
        map.put("emailVerified", Boolean.TRUE.equals(user.getEmailVerified()));
        map.put("emailVerifiedAt", user.getEmailVerifiedAt());
        map.put("emailAlertsConsent", Boolean.TRUE.equals(user.getEmailAlertsConsent()));
        map.put("pushAlertsConsent", Boolean.TRUE.equals(user.getPushAlertsConsent()));
        map.put("emailDeliveryConfigured", emailNotificationChannel.isEnabled());
        return map;
    }
}
