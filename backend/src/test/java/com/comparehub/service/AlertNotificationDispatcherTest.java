package com.comparehub.service;

import com.comparehub.exception.BadRequestException;
import com.comparehub.model.EmailUnsubscribeToken;
import com.comparehub.model.MerchantOffer;
import com.comparehub.model.Notification;
import com.comparehub.model.PriceAlert;
import com.comparehub.model.PriceAlertEvent;
import com.comparehub.model.Product;
import com.comparehub.model.User;
import com.comparehub.notification.channel.EmailNotificationChannel;
import com.comparehub.notification.channel.PushNotificationChannel;
import com.comparehub.repository.EmailUnsubscribeTokenRepository;
import com.comparehub.repository.EmailVerificationTokenRepository;
import com.comparehub.repository.NotificationRepository;
import com.comparehub.repository.PriceAlertEventRepository;
import com.comparehub.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AlertNotificationDispatcherTest {

    @Mock
    private EmailNotificationChannel emailChannel;
    @Mock
    private PushNotificationChannel pushChannel;
    @Mock
    private NotificationRepository notificationRepository;
    @Mock
    private PriceAlertEventRepository eventRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private EmailVerificationTokenRepository tokenRepository;
    @Mock
    private EmailUnsubscribeTokenRepository unsubscribeTokenRepository;

    private PriceAlert buildAlert(boolean emailConsent, boolean emailVerified, String existingUnsubHash) {
        User user = User.builder()
                .id(1L)
                .name("Sahil")
                .email("sahil@example.com")
                .emailAlertsConsent(emailConsent)
                .emailVerified(emailVerified)
                .unsubscribeTokenHash(existingUnsubHash)
                .build();
        Product product = Product.builder().id(10L).name("Apple iPhone 15 Pro").brand("Apple").category("Smartphones").build();
        return PriceAlert.builder()
                .id(50L)
                .user(user)
                .product(product)
                .targetPrice(new BigDecimal("125000.00"))
                .active(true)
                .build();
    }

    private MerchantOffer buildOffer() {
        return MerchantOffer.builder()
                .id(77L)
                .merchant("Amazon")
                .price(new BigDecimal("122990.00"))
                .productUrl("https://www.amazon.in/dp/B0CHX1W1XY")
                .isVerified(true)
                .verificationStatus("VERIFIED_LIVE")
                .lastVerifiedAt(Instant.now())
                .build();
    }

    private EmailVerificationService realVerificationService() {
        EmailVerificationService svc = new EmailVerificationService(userRepository, tokenRepository, emailChannel);
        svc.setUnsubscribeTokenRepository(unsubscribeTokenRepository);
        return svc;
    }

    @Test
    void doesNotRotateExistingUnsubscribeTokenWhenConsentDisabled() {
        String priorRaw = "prior-valid-unsub-token";
        String priorHash = EmailVerificationService.sha256Hex(priorRaw);
        PriceAlert alert = buildAlert(false, true, priorHash);

        AlertNotificationDispatcher dispatcher = new AlertNotificationDispatcher(
                emailChannel, pushChannel, notificationRepository, eventRepository);
        dispatcher.setEmailVerificationService(realVerificationService());

        AlertNotificationDispatcher.DeliveryResult result = dispatcher.dispatchPriceDrop(alert, buildOffer());

        assertThat(result.status()).isEqualTo("SKIPPED_NO_CONSENT");
        assertThat(alert.getUser().getUnsubscribeTokenHash()).isEqualTo(priorHash);
        verify(userRepository, never()).save(any());
        verify(emailChannel, never()).sendEmailWithRetry(anyString(), anyString(), anyString());
    }

    @Test
    void doesNotRotateExistingUnsubscribeTokenWhenEmailUnverified() {
        String priorHash = EmailVerificationService.sha256Hex("prior-token");
        PriceAlert alert = buildAlert(true, false, priorHash);

        AlertNotificationDispatcher dispatcher = new AlertNotificationDispatcher(
                emailChannel, pushChannel, notificationRepository, eventRepository);
        dispatcher.setEmailVerificationService(realVerificationService());

        AlertNotificationDispatcher.DeliveryResult result = dispatcher.dispatchPriceDrop(alert, buildOffer());

        assertThat(result.status()).isEqualTo("SKIPPED_UNVERIFIED_EMAIL");
        assertThat(alert.getUser().getUnsubscribeTokenHash()).isEqualTo(priorHash);
        verify(userRepository, never()).save(any());
        verify(emailChannel, never()).sendEmailWithRetry(anyString(), anyString(), anyString());
    }

    @Test
    void doesNotRotateExistingUnsubscribeTokenWhenSmtpDisabled() {
        String priorHash = EmailVerificationService.sha256Hex("prior-token");
        PriceAlert alert = buildAlert(true, true, priorHash);
        when(emailChannel.isEnabled()).thenReturn(false);

        AlertNotificationDispatcher dispatcher = new AlertNotificationDispatcher(
                emailChannel, pushChannel, notificationRepository, eventRepository);
        dispatcher.setEmailVerificationService(realVerificationService());

        AlertNotificationDispatcher.DeliveryResult result = dispatcher.dispatchPriceDrop(alert, buildOffer());

        assertThat(result.status()).isEqualTo("FAILED");
        assertThat(alert.getUser().getUnsubscribeTokenHash()).isEqualTo(priorHash);
        verify(userRepository, never()).save(any());
        verify(emailChannel, never()).sendEmailWithRetry(anyString(), anyString(), anyString());
    }

    @Test
    void preservesPreviouslyDeliveredUnsubscribeTokenWhenSmtpDeliveryFails() {
        String priorRaw = "prior-delivered-unsub-token";
        String priorHash = EmailVerificationService.sha256Hex(priorRaw);
        PriceAlert alert = buildAlert(true, true, priorHash);
        EmailVerificationService verificationService = realVerificationService();

        when(emailChannel.isEnabled()).thenReturn(true);
        when(emailChannel.sendEmailWithRetry(anyString(), anyString(), anyString()))
                .thenReturn(new EmailNotificationChannel.DeliveryOutcome(false, 3, 2, "SMTP connection refused"));

        AlertNotificationDispatcher dispatcher = new AlertNotificationDispatcher(
                emailChannel, pushChannel, notificationRepository, eventRepository);
        dispatcher.setEmailVerificationService(verificationService);

        AlertNotificationDispatcher.DeliveryResult result = dispatcher.dispatchPriceDrop(alert, buildOffer());

        assertThat(result.status()).isEqualTo("FAILED");
        assertThat(result.message()).contains("SMTP connection refused");
        assertThat(alert.getUser().getUnsubscribeTokenHash()).isEqualTo(priorHash);
        verify(userRepository, never()).save(any());
        verify(notificationRepository, never()).save(any());

        ArgumentCaptor<PriceAlertEvent> eventCaptor = ArgumentCaptor.forClass(PriceAlertEvent.class);
        verify(eventRepository).save(eventCaptor.capture());
        assertThat(eventCaptor.getValue().getRetryCount()).isEqualTo(2);
        assertThat(eventCaptor.getValue().getFailureReason()).contains("SMTP connection refused");

        // Verify the old unsubscribe token still works after the failed email dispatch
        when(userRepository.consumeLegacyUnsubscribeToken(priorHash)).thenAnswer(inv -> {
            alert.getUser().setEmailAlertsConsent(false);
            alert.getUser().setPushAlertsConsent(false);
            alert.getUser().setUnsubscribeTokenHash(null);
            return 1;
        });
        Map<String, Object> unsub = verificationService.unsubscribeByToken(priorRaw);
        assertThat(unsub.get("unsubscribed")).isEqualTo(true);
        assertThat(alert.getUser().getEmailAlertsConsent()).isFalse();
    }

    @Test
    void commitsFreshUnsubscribeTokenAndSendsOnlyAfterConfirmedDelivery() {
        String priorHash = EmailVerificationService.sha256Hex("prior-old-token");
        PriceAlert alert = buildAlert(true, true, priorHash);
        EmailVerificationService verificationService = realVerificationService();

        when(emailChannel.isEnabled()).thenReturn(true);
        ArgumentCaptor<String> bodyCaptor = ArgumentCaptor.forClass(String.class);
        when(emailChannel.sendEmailWithRetry(eq("sahil@example.com"), anyString(), bodyCaptor.capture()))
                .thenReturn(new EmailNotificationChannel.DeliveryOutcome(true, 2, 1, null));
        when(notificationRepository.save(any(Notification.class))).thenAnswer(inv -> inv.getArgument(0));
        when(unsubscribeTokenRepository.save(any(EmailUnsubscribeToken.class))).thenAnswer(inv -> inv.getArgument(0));

        AlertNotificationDispatcher dispatcher = new AlertNotificationDispatcher(
                emailChannel, pushChannel, notificationRepository, eventRepository);
        dispatcher.setEmailVerificationService(verificationService);

        AlertNotificationDispatcher.DeliveryResult result = dispatcher.dispatchPriceDrop(alert, buildOffer());

        assertThat(result.status()).isEqualTo("SENT");
        String body = bodyCaptor.getValue();
        assertThat(body).contains("/verify-email?unsubscribe=");
        String sentRawToken = body.substring(body.indexOf("unsubscribe=") + 12).trim();
        String expectedHash = EmailVerificationService.sha256Hex(sentRawToken);

        ArgumentCaptor<EmailUnsubscribeToken> savedTokenCaptor = ArgumentCaptor.forClass(EmailUnsubscribeToken.class);
        verify(unsubscribeTokenRepository, times(1)).save(savedTokenCaptor.capture());
        assertThat(savedTokenCaptor.getValue().getTokenHash()).isEqualTo(expectedHash);
        assertThat(savedTokenCaptor.getValue().getStatus()).isEqualTo(EmailUnsubscribeToken.STATUS_ACTIVE);
        assertThat(alert.getUser().getUnsubscribeTokenHash()).isEqualTo(priorHash);
        verify(notificationRepository, times(1)).save(any(Notification.class));

        ArgumentCaptor<PriceAlertEvent> eventCaptor = ArgumentCaptor.forClass(PriceAlertEvent.class);
        verify(eventRepository).save(eventCaptor.capture());
        assertThat(eventCaptor.getValue().getDeliveryStatus()).isEqualTo("SENT");
        assertThat(eventCaptor.getValue().getRetryCount()).isEqualTo(1);
    }

    @Test
    void multiTokenDispatchPersistsBeforeSmtpKeepsPriorLinksAndRevokesOnlyFailedEmailToken() {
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
        when(notificationRepository.save(any(Notification.class))).thenAnswer(inv -> inv.getArgument(0));
        when(emailChannel.isEnabled()).thenReturn(true);

        EmailVerificationService verificationService = realVerificationService();
        verificationService.setUnsubscribeTokenRepository(unsubRepo);
        AlertNotificationDispatcher dispatcher = new AlertNotificationDispatcher(
                emailChannel, pushChannel, notificationRepository, eventRepository);
        dispatcher.setEmailVerificationService(verificationService);

        PriceAlert alert = buildAlert(true, true, null);

        // Email 1 & Email 2 both succeed -> persisted before SMTP, both remain valid
        ArgumentCaptor<String> bodyCaptor = ArgumentCaptor.forClass(String.class);
        when(emailChannel.sendEmailWithRetry(eq("sahil@example.com"), anyString(), bodyCaptor.capture()))
                .thenReturn(new EmailNotificationChannel.DeliveryOutcome(true, 1, 0, null));

        InOrder order = inOrder(unsubRepo, emailChannel);
        assertThat(dispatcher.dispatchPriceDrop(alert, buildOffer()).status()).isEqualTo("SENT");
        order.verify(unsubRepo).save(any(EmailUnsubscribeToken.class));
        order.verify(emailChannel).sendEmailWithRetry(eq("sahil@example.com"), anyString(), anyString());

        assertThat(dispatcher.dispatchPriceDrop(alert, buildOffer()).status()).isEqualTo("SENT");

        String raw1 = bodyCaptor.getAllValues().get(0).split("unsubscribe=")[1].trim();
        String raw2 = bodyCaptor.getAllValues().get(1).split("unsubscribe=")[1].trim();
        assertThat(raw1).isNotEqualTo(raw2);
        assertThat(verificationService.inspectUnsubscribeToken(raw1).get("valid")).isEqualTo(true);
        assertThat(verificationService.inspectUnsubscribeToken(raw2).get("valid")).isEqualTo(true);

        // Email 3 fails SMTP -> only token3 is revoked, links 1 and 2 stay valid
        when(emailChannel.sendEmailWithRetry(eq("sahil@example.com"), anyString(), bodyCaptor.capture()))
                .thenReturn(new EmailNotificationChannel.DeliveryOutcome(false, 3, 2, "SMTP failure"));
        assertThat(dispatcher.dispatchPriceDrop(alert, buildOffer()).status()).isEqualTo("FAILED");
        String raw3 = bodyCaptor.getAllValues().get(2).split("unsubscribe=")[1].trim();

        assertThat(verificationService.inspectUnsubscribeToken(raw3).get("valid")).isEqualTo(false);
        assertThatThrownBy(() -> verificationService.unsubscribeByToken(raw3))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("no longer valid");
        assertThat(verificationService.inspectUnsubscribeToken(raw1).get("valid")).isEqualTo(true);
        assertThat(verificationService.inspectUnsubscribeToken(raw2).get("valid")).isEqualTo(true);

        // Redeeming email 1's older link succeeds
        assertThat(verificationService.unsubscribeByToken(raw1).get("unsubscribed")).isEqualTo(true);
        assertThat(alert.getUser().getEmailAlertsConsent()).isFalse();
    }

    @Test
    void abortsBeforeSmtpIfTokenPersistenceFailsBeforeSend() {
        EmailUnsubscribeTokenRepository unsubRepo = mock(EmailUnsubscribeTokenRepository.class);
        when(unsubRepo.save(any(EmailUnsubscribeToken.class)))
                .thenThrow(new RuntimeException("Simulated DB failure"));
        when(emailChannel.isEnabled()).thenReturn(true);

        EmailVerificationService verificationService = realVerificationService();
        verificationService.setUnsubscribeTokenRepository(unsubRepo);
        AlertNotificationDispatcher dispatcher = new AlertNotificationDispatcher(
                emailChannel, pushChannel, notificationRepository, eventRepository);
        dispatcher.setEmailVerificationService(verificationService);

        PriceAlert alert = buildAlert(true, true, null);
        AlertNotificationDispatcher.DeliveryResult result = dispatcher.dispatchPriceDrop(alert, buildOffer());

        assertThat(result.status()).isEqualTo("FAILED");
        assertThat(result.message()).contains("persist unsubscribe token");
        verify(emailChannel, never()).sendEmailWithRetry(anyString(), anyString(), anyString());
        verify(notificationRepository, never()).save(any(Notification.class));
        verify(eventRepository, times(1)).save(any(PriceAlertEvent.class));
    }
}
