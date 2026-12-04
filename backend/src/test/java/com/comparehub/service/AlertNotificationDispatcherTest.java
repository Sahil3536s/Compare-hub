package com.comparehub.service;

import com.comparehub.model.MerchantOffer;
import com.comparehub.model.Notification;
import com.comparehub.model.PriceAlert;
import com.comparehub.model.PriceAlertEvent;
import com.comparehub.model.Product;
import com.comparehub.model.User;
import com.comparehub.notification.channel.EmailNotificationChannel;
import com.comparehub.notification.channel.PushNotificationChannel;
import com.comparehub.repository.NotificationRepository;
import com.comparehub.repository.PriceAlertEventRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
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
    private EmailVerificationService emailVerificationService;

    private PriceAlert buildAlert(boolean emailConsent, boolean emailVerified) {
        User user = User.builder()
                .id(1L)
                .name("Sahil")
                .email("sahil@example.com")
                .emailAlertsConsent(emailConsent)
                .emailVerified(emailVerified)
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

    @Test
    void skipsWhenUserHasNotGrantedEmailConsent() {
        AlertNotificationDispatcher dispatcher = new AlertNotificationDispatcher(
                emailChannel, pushChannel, notificationRepository, eventRepository);

        AlertNotificationDispatcher.DeliveryResult result =
                dispatcher.dispatchPriceDrop(buildAlert(false, true), buildOffer());

        assertThat(result.status()).isEqualTo("SKIPPED_NO_CONSENT");
        verify(emailChannel, never()).sendEmailWithRetry(anyString(), anyString(), anyString());
        verify(notificationRepository, never()).save(any());
    }

    @Test
    void skipsWhenUserEmailNotVerified() {
        AlertNotificationDispatcher dispatcher = new AlertNotificationDispatcher(
                emailChannel, pushChannel, notificationRepository, eventRepository);

        AlertNotificationDispatcher.DeliveryResult result =
                dispatcher.dispatchPriceDrop(buildAlert(true, false), buildOffer());

        assertThat(result.status()).isEqualTo("SKIPPED_UNVERIFIED_EMAIL");
        verify(emailChannel, never()).sendEmailWithRetry(anyString(), anyString(), anyString());
    }

    @Test
    void recordsFailureAndRetryCountWhenEmailDeliveryFails() {
        AlertNotificationDispatcher dispatcher = new AlertNotificationDispatcher(
                emailChannel, pushChannel, notificationRepository, eventRepository);
        when(emailChannel.isEnabled()).thenReturn(true);
        when(emailChannel.sendEmailWithRetry(anyString(), anyString(), anyString()))
                .thenReturn(new EmailNotificationChannel.DeliveryOutcome(false, 3, 2, "SMTP connection refused"));

        AlertNotificationDispatcher.DeliveryResult result =
                dispatcher.dispatchPriceDrop(buildAlert(true, true), buildOffer());

        assertThat(result.status()).isEqualTo("FAILED");
        assertThat(result.message()).contains("SMTP connection refused");
        verify(notificationRepository, never()).save(any());

        ArgumentCaptor<PriceAlertEvent> eventCaptor = ArgumentCaptor.forClass(PriceAlertEvent.class);
        verify(eventRepository).save(eventCaptor.capture());
        assertThat(eventCaptor.getValue().getRetryCount()).isEqualTo(2);
        assertThat(eventCaptor.getValue().getFailureReason()).contains("SMTP connection refused");
    }

    @Test
    void confirmsSentAndEmbedsUnsubscribeLinkWhenEmailDeliverySucceeds() {
        AlertNotificationDispatcher dispatcher = new AlertNotificationDispatcher(
                emailChannel, pushChannel, notificationRepository, eventRepository);
        dispatcher.setEmailVerificationService(emailVerificationService);
        when(emailVerificationService.issueFreshUnsubscribeLink(any(User.class)))
                .thenReturn("http://localhost:3000/verify-email?unsubscribe=abc123");
        when(emailChannel.isEnabled()).thenReturn(true);
        when(emailChannel.sendEmailWithRetry(eq("sahil@example.com"), anyString(), contains("unsubscribe=abc123")))
                .thenReturn(new EmailNotificationChannel.DeliveryOutcome(true, 2, 1, null));
        when(notificationRepository.save(any(Notification.class))).thenAnswer(inv -> inv.getArgument(0));

        AlertNotificationDispatcher.DeliveryResult result =
                dispatcher.dispatchPriceDrop(buildAlert(true, true), buildOffer());

        assertThat(result.status()).isEqualTo("SENT");
        verify(emailChannel, times(1)).sendEmailWithRetry(eq("sahil@example.com"), anyString(), contains("unsubscribe=abc123"));
        verify(notificationRepository, times(1)).save(any(Notification.class));

        ArgumentCaptor<PriceAlertEvent> eventCaptor = ArgumentCaptor.forClass(PriceAlertEvent.class);
        verify(eventRepository).save(eventCaptor.capture());
        assertThat(eventCaptor.getValue().getDeliveryStatus()).isEqualTo("SENT");
        assertThat(eventCaptor.getValue().getRetryCount()).isEqualTo(1);
    }
}
