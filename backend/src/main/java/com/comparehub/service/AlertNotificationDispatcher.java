package com.comparehub.service;

import com.comparehub.model.*;
import com.comparehub.notification.channel.EmailNotificationChannel;
import com.comparehub.notification.channel.PushNotificationChannel;
import com.comparehub.repository.NotificationRepository;
import com.comparehub.repository.PriceAlertEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Instant;

/**
 * Dispatches verified price-drop notifications with user consent and verified-email enforcement.
 * Uses EmailNotificationChannel retry outcome and records delivery status, retry counts, and failures.
 * Never reports SENT unless delivery was confirmed by the mail transport.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AlertNotificationDispatcher {

    private final EmailNotificationChannel emailNotificationChannel;
    private final PushNotificationChannel pushNotificationChannel;
    private final NotificationRepository notificationRepository;
    private final PriceAlertEventRepository eventRepository;

    private EmailVerificationService emailVerificationService;

    @Autowired(required = false)
    public void setEmailVerificationService(EmailVerificationService emailVerificationService) {
        this.emailVerificationService = emailVerificationService;
    }

    public record DeliveryResult(String status, String channel, String message) {}

    public DeliveryResult dispatchPriceDrop(PriceAlert alert, MerchantOffer triggerOffer) {
        User user = alert.getUser();
        Product product = alert.getProduct();

        // 1. Enforce explicit user consent first (never touch unsubscribe tokens)
        if (!Boolean.TRUE.equals(user.getEmailAlertsConsent())) {
            recordEvent(alert, product, triggerOffer, "NOTIFICATION_SKIPPED", "EMAIL", "SKIPPED_NO_CONSENT",
                    "User has not opted in to email price alerts.", 0, null);
            return new DeliveryResult("SKIPPED_NO_CONSENT", "EMAIL", "Email alerts consent not granted.");
        }

        // 2. Enforce verified email ownership second (never touch unsubscribe tokens)
        if (!Boolean.TRUE.equals(user.getEmailVerified()) || user.getEmail() == null || user.getEmail().isBlank()) {
            recordEvent(alert, product, triggerOffer, "NOTIFICATION_SKIPPED", "EMAIL", "SKIPPED_UNVERIFIED_EMAIL",
                    "User email address is not verified.", 0, null);
            return new DeliveryResult("SKIPPED_UNVERIFIED_EMAIL", "EMAIL", "User email address is not verified.");
        }

        // 3. Enforce configured and enabled SMTP delivery channel before preparing token rotation
        if (emailNotificationChannel == null || !emailNotificationChannel.isEnabled()) {
            String reason = "Email delivery channel is disabled or SMTP is not configured.";
            recordEvent(alert, product, triggerOffer, "NOTIFICATION_FAILED", "EMAIL", "FAILED",
                    reason, 0, reason);
            return new DeliveryResult("FAILED", "EMAIL", reason);
        }

        // 4. Persist fresh multi-token unsubscribe link BEFORE SMTP dispatch; abort if DB persistence fails
        EmailVerificationService.PreparedUnsubscribeLink preparedUnsubscribe = null;
        String unsubscribeFooter = "";
        if (emailVerificationService != null) {
            try {
                preparedUnsubscribe = emailVerificationService.persistUnsubscribeLinkBeforeSend(user);
                if (preparedUnsubscribe != null && preparedUnsubscribe.url() != null) {
                    unsubscribeFooter = "\n\nUnsubscribe from price alert emails: " + preparedUnsubscribe.url();
                }
            } catch (Exception ex) {
                String err = truncateError("Failed to persist unsubscribe token before email dispatch: " + ex.getMessage());
                log.warn("Aborting email dispatch for alert {} because unsubscribe token persistence failed: {}",
                        alert.getId(), err);
                recordEvent(alert, product, triggerOffer, "NOTIFICATION_FAILED", "EMAIL", "FAILED", err, 0, err);
                return new DeliveryResult("FAILED", "EMAIL", err);
            }
        }

        String title = String.format("Price Drop Alert: %s is now ₹%s",
                product.getName(), triggerOffer.getPrice().stripTrailingZeros().toPlainString());

        String safeProductUrl = sanitizeHttpUrl(triggerOffer.getProductUrl());
        String linkSegment = safeProductUrl != null
                ? "Verified product link: " + safeProductUrl
                : "Verified retailer offer available in CompareHub.";

        String body = String.format(
                "%s dropped to ₹%s on %s (your target: ₹%s). %s%s",
                product.getName(),
                triggerOffer.getPrice().stripTrailingZeros().toPlainString(),
                triggerOffer.getMerchant(),
                alert.getTargetPrice().stripTrailingZeros().toPlainString(),
                linkSegment,
                unsubscribeFooter
        );

        Notification notification = Notification.builder()
                .user(user)
                .type(NotificationType.PRICE_DROP)
                .title(title)
                .message(body)
                .read(false)
                .createdAt(Instant.now())
                .metadata("productId=" + product.getId() + ",merchant=" + triggerOffer.getMerchant())
                .build();

        try {
            EmailNotificationChannel.DeliveryOutcome outcome =
                    emailNotificationChannel.sendEmailWithRetry(user.getEmail(), title, body);

            if (outcome == null || !outcome.delivered()) {
                revokeNewlyPreparedToken(preparedUnsubscribe);
                String err = truncateError(outcome != null && outcome.errorMessage() != null
                        ? outcome.errorMessage() : "Email delivery error");
                recordEvent(alert, product, triggerOffer, "NOTIFICATION_FAILED", "EMAIL", "FAILED",
                        err, outcome != null ? outcome.retryCount() : 0, err);
                return new DeliveryResult("FAILED", "EMAIL", err);
            }

            notificationRepository.save(notification);
            recordEvent(alert, product, triggerOffer, "NOTIFICATION_SENT", "EMAIL", "SENT",
                    "Email alert confirmed delivered to " + user.getEmail(), outcome.retryCount(), null);

            if (Boolean.TRUE.equals(user.getPushAlertsConsent()) && pushNotificationChannel.isEnabled()) {
                try {
                    pushNotificationChannel.send(notification);
                } catch (Exception pushEx) {
                    log.warn("Push channel failed for alert {}: {}", alert.getId(), pushEx.getMessage());
                }
            }

            return new DeliveryResult("SENT", "EMAIL", "Delivered to " + user.getEmail());
        } catch (Exception ex) {
            revokeNewlyPreparedToken(preparedUnsubscribe);
            String err = truncateError(ex.getMessage() != null ? ex.getMessage() : "Email delivery error");
            log.warn("Failed to deliver price alert {} via email: {}", alert.getId(), err);
            recordEvent(alert, product, triggerOffer, "NOTIFICATION_FAILED", "EMAIL", "FAILED", err, 0, err);
            return new DeliveryResult("FAILED", "EMAIL", err);
        }
    }

    private void revokeNewlyPreparedToken(EmailVerificationService.PreparedUnsubscribeLink prepared) {
        if (emailVerificationService == null || prepared == null || prepared.tokenHash() == null) {
            return;
        }
        try {
            emailVerificationService.revokePreparedUnsubscribeToken(prepared.tokenHash());
        } catch (Exception revokeEx) {
            log.warn("Failed to revoke undelivered unsubscribe token: {}", revokeEx.getMessage());
        }
    }

    private static String sanitizeHttpUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return null;
        }
        String trimmed = rawUrl.trim();
        String lower = trimmed.toLowerCase(java.util.Locale.ROOT);
        if (lower.startsWith("https://") || lower.startsWith("http://")) {
            return trimmed;
        }
        return null;
    }

    private static String truncateError(String err) {
        return err.length() > 480 ? err.substring(0, 480) : err;
    }

    private void recordEvent(
            PriceAlert alert,
            Product product,
            MerchantOffer offer,
            String eventType,
            String channel,
            String deliveryStatus,
            String message,
            int retryCount,
            String failureReason
    ) {
        if (eventRepository == null) return;
        eventRepository.save(PriceAlertEvent.builder()
                .alert(alert)
                .product(product)
                .eventType(eventType)
                .observedPrice(offer.getPrice())
                .merchant(offer.getMerchant())
                .productUrl(offer.getProductUrl())
                .channel(channel)
                .deliveryStatus(deliveryStatus)
                .message(message)
                .retryCount(retryCount)
                .failureReason(failureReason != null ? truncateError(failureReason) : null)
                .createdAt(Instant.now())
                .build());
    }
}
