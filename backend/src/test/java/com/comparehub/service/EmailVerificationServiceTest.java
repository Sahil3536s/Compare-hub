package com.comparehub.service;

import com.comparehub.exception.BadRequestException;
import com.comparehub.model.EmailUnsubscribeToken;
import com.comparehub.model.EmailVerificationToken;
import com.comparehub.model.User;
import com.comparehub.notification.channel.EmailNotificationChannel;
import com.comparehub.repository.EmailUnsubscribeTokenRepository;
import com.comparehub.repository.EmailVerificationTokenRepository;
import com.comparehub.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EmailVerificationServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private EmailVerificationTokenRepository tokenRepository;
    @Mock
    private EmailNotificationChannel emailNotificationChannel;

    @InjectMocks
    private EmailVerificationService verificationService;

    private User unverifiedUser() {
        return User.builder()
                .id(10L)
                .name("Sahil")
                .email("sahil@example.com")
                .passwordHash("hashed")
                .emailVerified(false)
                .emailAlertsConsent(false)
                .pushAlertsConsent(false)
                .verificationSendCountHour(0)
                .build();
    }

    @Test
    void issuesHashedSingleUseTokenAndExtractsPlaintextOnlyInVerificationLink() {
        User user = unverifiedUser();
        when(userRepository.findById(10L)).thenReturn(Optional.of(user));
        when(tokenRepository.findByUserIdAndUsedAtIsNull(10L)).thenReturn(List.of());
        when(emailNotificationChannel.sendVerificationEmail(eq("sahil@example.com"), eq("Sahil"), anyString()))
                .thenReturn(new EmailNotificationChannel.DeliveryOutcome(true, 1, 0, null));

        EmailVerificationService.VerificationDispatchResult result = verificationService.requestVerificationForUser(10L);

        assertThat(result.tokenIssued()).isTrue();
        assertThat(result.emailDelivered()).isTrue();
        assertThat(result.status()).isEqualTo("VERIFICATION_SENT");

        ArgumentCaptor<String> linkCaptor = ArgumentCaptor.forClass(String.class);
        verify(emailNotificationChannel).sendVerificationEmail(eq("sahil@example.com"), eq("Sahil"), linkCaptor.capture());
        String rawToken = linkCaptor.getValue().substring(linkCaptor.getValue().indexOf("token=") + 6);

        ArgumentCaptor<EmailVerificationToken> savedTokenCaptor = ArgumentCaptor.forClass(EmailVerificationToken.class);
        verify(tokenRepository).save(savedTokenCaptor.capture());
        EmailVerificationToken stored = savedTokenCaptor.getValue();

        assertThat(stored.getTokenHash()).hasSize(64);
        assertThat(stored.getTokenHash()).isNotEqualTo(rawToken);
        assertThat(stored.getTokenHash()).isEqualTo(EmailVerificationService.sha256Hex(rawToken));
        assertThat(stored.getExpiresAt()).isAfter(Instant.now().plus(23, ChronoUnit.HOURS));
    }

    @Test
    void reportsDeliveryUnavailableHonestlyWhenSmtpNotConfigured() {
        User user = unverifiedUser();
        when(userRepository.findById(10L)).thenReturn(Optional.of(user));
        when(tokenRepository.findByUserIdAndUsedAtIsNull(10L)).thenReturn(List.of());
        when(emailNotificationChannel.sendVerificationEmail(anyString(), anyString(), anyString()))
                .thenReturn(new EmailNotificationChannel.DeliveryOutcome(
                        false, 0, 0, "Email notifications are disabled (EMAIL_NOTIFICATIONS_ENABLED=false)."));

        EmailVerificationService.VerificationDispatchResult result = verificationService.requestVerificationForUser(10L);

        assertThat(result.tokenIssued()).isTrue();
        assertThat(result.emailDelivered()).isFalse();
        assertThat(result.status()).isEqualTo("DELIVERY_UNAVAILABLE");
        assertThat(result.message()).contains("EMAIL_NOTIFICATIONS_ENABLED=false");
    }

    @Test
    void rejectsResendDuringCooldownAndHourlyLimitAbuse() {
        User cooldownUser = unverifiedUser();
        cooldownUser.setLastVerificationSentAt(Instant.now().minusSeconds(15));
        when(userRepository.findById(10L)).thenReturn(Optional.of(cooldownUser));

        assertThatThrownBy(() -> verificationService.requestVerificationForUser(10L))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("wait");

        User hourlyUser = unverifiedUser();
        hourlyUser.setLastVerificationSentAt(Instant.now().minusSeconds(120));
        hourlyUser.setVerificationWindowStart(Instant.now().minus(10, ChronoUnit.MINUTES));
        hourlyUser.setVerificationSendCountHour(EmailVerificationService.MAX_SENDS_PER_HOUR);
        when(userRepository.findById(10L)).thenReturn(Optional.of(hourlyUser));

        assertThatThrownBy(() -> verificationService.requestVerificationForUser(10L))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Hourly email verification request limit reached");
    }

    @Test
    void publicResendDoesNotEnumerateUnknownOrCooldownEmails() {
        when(userRepository.findByEmail("unknown@example.com")).thenReturn(Optional.empty());
        Map<String, Object> unknownRes = verificationService.requestVerificationByEmail("unknown@example.com");
        assertThat(unknownRes.get("status")).isEqualTo("ACCEPTED");

        User cooldownUser = unverifiedUser();
        cooldownUser.setLastVerificationSentAt(Instant.now().minusSeconds(10));
        when(userRepository.findByEmail("sahil@example.com")).thenReturn(Optional.of(cooldownUser));
        when(userRepository.findById(10L)).thenReturn(Optional.of(cooldownUser));
        Map<String, Object> cooldownRes = verificationService.requestVerificationByEmail("sahil@example.com");

        assertThat(cooldownRes).isEqualTo(unknownRes);
        verify(tokenRepository, never()).save(any());
        verify(emailNotificationChannel, never()).sendVerificationEmail(anyString(), anyString(), anyString());
    }

    @Test
    void inspectMethodsAreReadOnlyAndDoNotConsumeTokensOrUnsubscribeUser() {
        User user = unverifiedUser();
        user.setEmailAlertsConsent(true);
        user.setUnsubscribeTokenHash(EmailVerificationService.sha256Hex("unsub-123"));

        EmailVerificationToken tok = EmailVerificationToken.builder()
                .id(5L)
                .user(user)
                .tokenHash(EmailVerificationService.sha256Hex("verify-123"))
                .expiresAt(Instant.now().plus(2, ChronoUnit.HOURS))
                .build();
        when(tokenRepository.findByTokenHash(EmailVerificationService.sha256Hex("verify-123")))
                .thenReturn(Optional.of(tok));
        when(userRepository.findByUnsubscribeTokenHash(EmailVerificationService.sha256Hex("unsub-123")))
                .thenReturn(Optional.of(user));

        Map<String, Object> verifyInspect = verificationService.inspectVerificationToken("verify-123");
        assertThat(verifyInspect.get("valid")).isEqualTo(true);
        assertThat(verifyInspect.get("requiresConfirmation")).isEqualTo(true);
        assertThat(tok.isUsed()).isFalse();
        assertThat(user.getEmailVerified()).isFalse();

        Map<String, Object> unsubInspect = verificationService.inspectUnsubscribeToken("unsub-123");
        assertThat(unsubInspect.get("valid")).isEqualTo(true);
        assertThat(unsubInspect.get("requiresConfirmation")).isEqualTo(true);
        assertThat(user.getEmailAlertsConsent()).isTrue();
    }

    @Test
    void verifiesValidTokenOnceAndRejectsExpiredReusedOrInvalidTokens() {
        User user = unverifiedUser();
        String raw = "valid-secret-token";
        EmailVerificationToken validToken = EmailVerificationToken.builder()
                .id(1L)
                .user(user)
                .tokenHash(EmailVerificationService.sha256Hex(raw))
                .expiresAt(Instant.now().plus(1, ChronoUnit.HOURS))
                .build();

        when(tokenRepository.findByTokenHash(EmailVerificationService.sha256Hex(raw)))
                .thenReturn(Optional.of(validToken));

        Map<String, Object> verified = verificationService.verifyToken(raw);
        assertThat(verified.get("verified")).isEqualTo(true);
        assertThat(user.getEmailVerified()).isTrue();
        assertThat(user.getEmailVerifiedAt()).isNotNull();
        assertThat(validToken.isUsed()).isTrue();

        // Reusing the same token must fail
        assertThatThrownBy(() -> verificationService.verifyToken(raw))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("already been used");

        // Expired token must fail
        String expiredRaw = "expired-token";
        EmailVerificationToken expiredToken = EmailVerificationToken.builder()
                .id(2L)
                .user(user)
                .tokenHash(EmailVerificationService.sha256Hex(expiredRaw))
                .expiresAt(Instant.now().minus(5, ChronoUnit.MINUTES))
                .build();
        when(tokenRepository.findByTokenHash(EmailVerificationService.sha256Hex(expiredRaw)))
                .thenReturn(Optional.of(expiredToken));

        assertThatThrownBy(() -> verificationService.verifyToken(expiredRaw))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("expired");

        // Unknown token must fail
        when(tokenRepository.findByTokenHash(EmailVerificationService.sha256Hex("unknown-token")))
                .thenReturn(Optional.empty());
        assertThatThrownBy(() -> verificationService.verifyToken("unknown-token"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Invalid");
    }

    @Test
    void blocksEnablingEmailAlertsWithoutVerifiedEmailAndSupportsUnsubscribe() {
        User user = unverifiedUser();
        when(userRepository.findById(10L)).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> verificationService.updatePreferences(10L, true, null))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("verify your email");

        // Verify email, then enable consent
        user.setEmailVerified(true);
        user.setEmailVerifiedAt(Instant.now());
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        Map<String, Object> enabled = verificationService.updatePreferences(10L, true, true);
        assertThat(enabled.get("emailAlertsConsent")).isEqualTo(true);
        assertThat(enabled.get("pushAlertsConsent")).isEqualTo(true);

        // Authenticated unsubscribe turns both off
        Map<String, Object> unsub = verificationService.unsubscribeUser(10L);
        assertThat(unsub.get("emailAlertsConsent")).isEqualTo(false);
        assertThat(unsub.get("pushAlertsConsent")).isEqualTo(false);

        // Token-based unsubscribe also disables notifications
        user.setEmailAlertsConsent(true);
        String link = verificationService.issueFreshUnsubscribeLink(user);
        String rawUnsub = link.substring(link.indexOf("unsubscribe=") + 12);
        String legacyHash = EmailVerificationService.sha256Hex(rawUnsub);
        when(userRepository.consumeLegacyUnsubscribeToken(legacyHash)).thenAnswer(inv -> {
            user.setEmailAlertsConsent(false);
            user.setPushAlertsConsent(false);
            user.setUnsubscribeTokenHash(null);
            return 1;
        });

        Map<String, Object> tokenUnsub = verificationService.unsubscribeByToken(rawUnsub);
        assertThat(tokenUnsub.get("unsubscribed")).isEqualTo(true);
        assertThat(user.getEmailAlertsConsent()).isFalse();
    }

    @Test
    void supportsMultipleActiveUnsubscribeTokensEnforcesSingleUseExpiryAndCrossUserIsolation() {
        EmailUnsubscribeTokenRepository unsubRepo = mock(EmailUnsubscribeTokenRepository.class);
        Map<String, EmailUnsubscribeToken> store = new HashMap<>();
        when(unsubRepo.save(any(EmailUnsubscribeToken.class))).thenAnswer(inv -> {
            EmailUnsubscribeToken t = inv.getArgument(0);
            store.put(t.getTokenHash(), t);
            return t;
        });
        when(unsubRepo.findByTokenHash(anyString())).thenAnswer(inv ->
                Optional.ofNullable(store.get(inv.<String>getArgument(0))));
        when(unsubRepo.consumeActiveToken(anyString())).thenAnswer(inv -> {
            EmailUnsubscribeToken t = store.get(inv.<String>getArgument(0));
            Instant now = Instant.now();
            if (t != null && EmailUnsubscribeToken.STATUS_ACTIVE.equals(t.getStatus())
                    && t.getUsedAt() == null && t.getRevokedAt() == null
                    && t.getExpiresAt() != null && t.getExpiresAt().isAfter(now)) {
                t.setStatus(EmailUnsubscribeToken.STATUS_USED);
                t.setUsedAt(now);
                return 1;
            }
            return 0;
        });
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        EmailVerificationService svc = new EmailVerificationService(userRepository, tokenRepository, emailNotificationChannel);
        svc.setUnsubscribeTokenRepository(unsubRepo);

        User userA = User.builder()
                .id(10L).name("User A").email("a@example.com").passwordHash("pw")
                .emailVerified(true).emailAlertsConsent(true).pushAlertsConsent(true).build();
        User userB = User.builder()
                .id(20L).name("User B").email("b@example.com").passwordHash("pw")
                .emailVerified(true).emailAlertsConsent(true).pushAlertsConsent(true).build();

        // Persist two tokens for User A (simulating two delivered emails)
        EmailVerificationService.PreparedUnsubscribeLink link1 = svc.persistUnsubscribeLinkBeforeSend(userA);
        EmailVerificationService.PreparedUnsubscribeLink link2 = svc.persistUnsubscribeLinkBeforeSend(userA);
        assertThat(link1.tokenHash()).isNotEqualTo(link2.tokenHash());

        // Both older link1 and newer link2 remain valid simultaneously
        assertThat(svc.inspectUnsubscribeToken(link1.rawToken()).get("valid")).isEqualTo(true);
        assertThat(svc.inspectUnsubscribeToken(link2.rawToken()).get("valid")).isEqualTo(true);

        // Revoking a failed delivery token only invalidates that token, not prior tokens
        EmailVerificationService.PreparedUnsubscribeLink failedLink = svc.persistUnsubscribeLinkBeforeSend(userA);
        svc.revokePreparedUnsubscribeToken(failedLink.tokenHash());
        assertThat(svc.inspectUnsubscribeToken(failedLink.rawToken()).get("valid")).isEqualTo(false);
        assertThat(svc.inspectUnsubscribeToken(link1.rawToken()).get("valid")).isEqualTo(true);

        // Redeeming older link1 succeeds, updates ONLY User A, and leaves User B untouched
        Map<String, Object> result = svc.unsubscribeByToken(link1.rawToken());
        assertThat(result.get("unsubscribed")).isEqualTo(true);
        assertThat(userA.getEmailAlertsConsent()).isFalse();
        assertThat(userA.getPushAlertsConsent()).isFalse();
        assertThat(userB.getEmailAlertsConsent()).isTrue();
        assertThat(userB.getPushAlertsConsent()).isTrue();

        // Reusing link1 fails (single-use)
        assertThatThrownBy(() -> svc.unsubscribeByToken(link1.rawToken()))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("already been used");

        // Link2 remains active until redeemed or expired
        assertThat(svc.inspectUnsubscribeToken(link2.rawToken()).get("valid")).isEqualTo(true);

        // Expired token fails
        store.get(link2.tokenHash()).setExpiresAt(Instant.now().minus(1, ChronoUnit.HOURS));
        assertThat(svc.inspectUnsubscribeToken(link2.rawToken()).get("valid")).isEqualTo(false);
        assertThatThrownBy(() -> svc.unsubscribeByToken(link2.rawToken()))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("expired");
    }
}
