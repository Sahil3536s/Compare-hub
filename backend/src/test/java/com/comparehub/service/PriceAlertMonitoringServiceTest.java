package com.comparehub.service;

import com.comparehub.dto.NormalizedProductOfferDto;
import com.comparehub.model.*;
import com.comparehub.notification.channel.EmailNotificationChannel;
import com.comparehub.provider.impl.AmazonProductProvider;
import com.comparehub.repository.MerchantOfferRepository;
import com.comparehub.repository.PriceAlertEventRepository;
import com.comparehub.repository.PriceAlertRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PriceAlertMonitoringServiceTest {

    @Mock
    private PriceAlertRepository alertRepository;
    @Mock
    private MerchantOfferRepository offerRepository;
    @Mock
    private PriceAlertEventRepository eventRepository;
    @Mock
    private VerifiedOfferPersistenceService persistenceService;
    @Mock
    private AlertNotificationDispatcher dispatcher;
    @Mock
    private AmazonProductProvider amazonProvider;
    @Mock
    private EmailNotificationChannel emailChannel;

    private PriceAlert buildAlert(Long id, Long userId, Product product, String targetPrice) {
        User user = User.builder()
                .id(userId)
                .name("User " + userId)
                .email("user" + userId + "@example.com")
                .emailAlertsConsent(true)
                .emailVerified(true)
                .build();
        return PriceAlert.builder()
                .id(id)
                .user(user)
                .product(product)
                .targetPrice(new BigDecimal(targetPrice))
                .active(true)
                .alertStatus("ACTIVE")
                .notificationStatus("PENDING")
                .build();
    }

    @Test
    void doesNotQueryUnconfiguredProviderAndReportsUnavailableStatus() {
        when(amazonProvider.isLiveMode()).thenReturn(false);
        when(emailChannel.isEnabled()).thenReturn(false);
        PriceAlertMonitoringService service = new PriceAlertMonitoringService(
                alertRepository, offerRepository, eventRepository, persistenceService,
                dispatcher, emailChannel, List.of(amazonProvider));

        Product phone = Product.builder().id(1L).name("Samsung Galaxy S24 Ultra").category("Smartphones").build();
        PriceAlert alert = buildAlert(10L, 1L, phone, "115000");

        when(alertRepository.findActiveAlertsWithUserAndProduct()).thenReturn(List.of(alert));
        when(offerRepository.findByProductIdOrderByPriceAsc(1L)).thenReturn(List.of());

        PriceAlertMonitoringService.MonitorRunSummary summary = service.runScheduledMonitoringCycle();
        assertThat(summary.executed()).isTrue();
        assertThat(summary.liveProvidersQueried()).isEqualTo(0);
        assertThat(summary.alertsTriggered()).isEqualTo(0);
        verify(amazonProvider, never()).searchProducts(any(), anyInt(), anyInt());

        PriceAlertMonitoringService.MonitorStatus status = service.getMonitorStatus();
        assertThat(status.liveRetailerAvailable()).isFalse();
        assertThat(status.emailDeliveryConfigured()).isFalse();
    }

    @Test
    void rejectsStaleOffersAndTriggersOnlyOnFreshVerifiedOfferAboveOrBelowTarget() {
        when(amazonProvider.isLiveMode()).thenReturn(false);
        PriceAlertMonitoringService service = new PriceAlertMonitoringService(
                alertRepository, offerRepository, eventRepository, persistenceService,
                dispatcher, emailChannel, List.of(amazonProvider));

        Product phone = Product.builder().id(2L).name("Apple iPhone 15 Pro").category("Smartphones").build();
        PriceAlert alert = buildAlert(20L, 1L, phone, "125000");

        MerchantOffer staleOffer = MerchantOffer.builder()
                .id(1L).product(phone).merchant("Amazon").price(new BigDecimal("110000"))
                .productUrl("https://www.amazon.in/dp/B0STALE")
                .isVerified(true).verificationStatus("VERIFIED_LIVE")
                .lastVerifiedAt(Instant.now().minus(72, ChronoUnit.HOURS))
                .build();

        when(alertRepository.findActiveAlertsWithUserAndProduct()).thenReturn(List.of(alert));
        when(offerRepository.findByProductIdOrderByPriceAsc(2L)).thenReturn(List.of(staleOffer));

        PriceAlertMonitoringService.MonitorRunSummary staleRun = service.evaluateActiveAlerts();
        assertThat(staleRun.alertsTriggered()).isEqualTo(0);
        verify(dispatcher, never()).dispatchPriceDrop(any(), any());

        // Now test price above target with fresh VERIFIED_LIVE offer
        MerchantOffer highFreshOffer = MerchantOffer.builder()
                .id(2L).product(phone).merchant("Amazon").price(new BigDecimal("129900"))
                .productUrl("https://www.amazon.in/dp/B0HIGH")
                .isVerified(true).verificationStatus("VERIFIED_LIVE")
                .lastVerifiedAt(Instant.now())
                .build();
        when(offerRepository.findByProductIdOrderByPriceAsc(2L)).thenReturn(List.of(highFreshOffer));

        PriceAlertMonitoringService.MonitorRunSummary aboveTargetRun = service.evaluateActiveAlerts();
        assertThat(aboveTargetRun.alertsTriggered()).isEqualTo(0);
        assertThat(alert.getLastCheckedPrice()).isEqualByComparingTo("129900");

        // Now test price reaching target -> triggers & sends
        MerchantOffer targetOffer = MerchantOffer.builder()
                .id(3L).product(phone).merchant("Amazon").price(new BigDecimal("124900"))
                .productUrl("https://www.amazon.in/dp/B0LOW")
                .isVerified(true).verificationStatus("VERIFIED_LIVE")
                .lastVerifiedAt(Instant.now())
                .build();
        when(offerRepository.findByProductIdOrderByPriceAsc(2L)).thenReturn(List.of(targetOffer));
        when(dispatcher.dispatchPriceDrop(alert, targetOffer))
                .thenReturn(new AlertNotificationDispatcher.DeliveryResult("SENT", "EMAIL", "Delivered"));

        PriceAlertMonitoringService.MonitorRunSummary triggeredRun = service.evaluateActiveAlerts();
        assertThat(triggeredRun.alertsTriggered()).isEqualTo(1);
        assertThat(triggeredRun.notificationsSent()).isEqualTo(1);
        assertThat(alert.getAlertStatus()).isEqualTo("TRIGGERED");
        assertThat(alert.getTriggeredPrice()).isEqualByComparingTo("124900");
        assertThat(alert.getTriggeredMerchant()).isEqualTo("Amazon");
        assertThat(alert.getTriggeredProductUrl()).isEqualTo("https://www.amazon.in/dp/B0LOW");

        // Duplicate prevention on same price
        PriceAlertMonitoringService.MonitorRunSummary dupRun = service.evaluateActiveAlerts();
        assertThat(dupRun.duplicateSuppressed()).isEqualTo(1);
        assertThat(dupRun.notificationsSent()).isEqualTo(0);
        verify(dispatcher, times(1)).dispatchPriceDrop(alert, targetOffer);
    }

    @Test
    void groupsMultipleAlertsForOneProductIntoSingleProviderQuery() {
        when(amazonProvider.isLiveMode()).thenReturn(true);
        when(amazonProvider.searchProducts("Pixel 9", 1, 5)).thenReturn(List.of(
                NormalizedProductOfferDto.builder().title("Google Pixel 9").price(new BigDecimal("74999")).build()
        ));

        PriceAlertMonitoringService service = new PriceAlertMonitoringService(
                alertRepository, offerRepository, eventRepository, persistenceService,
                dispatcher, emailChannel, List.of(amazonProvider));

        Product pixel = Product.builder().id(3L).name("Pixel 9").brand("Google").category("Smartphones").build();
        PriceAlert alert1 = buildAlert(31L, 1L, pixel, "75000");
        PriceAlert alert2 = buildAlert(32L, 2L, pixel, "70000");

        MerchantOffer offer = MerchantOffer.builder()
                .id(5L).product(pixel).merchant("Amazon").price(new BigDecimal("74999"))
                .productUrl("https://www.amazon.in/dp/B0PIXEL9")
                .isVerified(true).verificationStatus("VERIFIED_LIVE")
                .lastVerifiedAt(Instant.now())
                .build();

        when(alertRepository.findActiveAlertsWithUserAndProduct()).thenReturn(List.of(alert1, alert2));
        when(offerRepository.findByProductIdOrderByPriceAsc(3L)).thenReturn(List.of(offer));
        when(dispatcher.dispatchPriceDrop(alert1, offer))
                .thenReturn(new AlertNotificationDispatcher.DeliveryResult("SENT", "EMAIL", "Delivered"));

        PriceAlertMonitoringService.MonitorRunSummary summary = service.evaluateActiveAlerts();

        assertThat(summary.activeAlertsCount()).isEqualTo(2);
        assertThat(summary.productsEvaluated()).isEqualTo(1);
        assertThat(summary.liveProvidersQueried()).isEqualTo(1);
        assertThat(summary.alertsTriggered()).isEqualTo(1);
        verify(amazonProvider, times(1)).searchProducts("Pixel 9", 1, 5);
        verify(dispatcher, times(1)).dispatchPriceDrop(alert1, offer);
        verify(dispatcher, never()).dispatchPriceDrop(eq(alert2), any());
    }

    @Test
    void evaluateAlertsForUserOnlyEvaluatesThatUsersAlertsAndEnforcesCooldown() {
        when(amazonProvider.isLiveMode()).thenReturn(false);
        PriceAlertMonitoringService service = new PriceAlertMonitoringService(
                alertRepository, offerRepository, eventRepository, persistenceService,
                dispatcher, emailChannel, List.of(amazonProvider));

        Product phone = Product.builder().id(4L).name("OnePlus 13").category("Smartphones").build();
        PriceAlert user1Alert = buildAlert(41L, 1L, phone, "69999");

        MerchantOffer verifiedOffer = MerchantOffer.builder()
                .id(11L).product(phone).merchant("Amazon").price(new BigDecimal("64999"))
                .productUrl("https://www.amazon.in/dp/B0ONEPLUS13")
                .isVerified(true).verificationStatus("VERIFIED_LIVE")
                .lastVerifiedAt(Instant.now())
                .build();

        when(alertRepository.findActiveAlertsWithUserAndProductByUserId(1L)).thenReturn(List.of(user1Alert));
        when(offerRepository.findByProductIdOrderByPriceAsc(4L)).thenReturn(List.of(verifiedOffer));
        when(dispatcher.dispatchPriceDrop(user1Alert, verifiedOffer))
                .thenReturn(new AlertNotificationDispatcher.DeliveryResult("SENT", "EMAIL", "Delivered"));

        PriceAlertMonitoringService.MonitorRunSummary summary = service.evaluateAlertsForUser(1L);

        assertThat(summary.executed()).isTrue();
        assertThat(summary.activeAlertsCount()).isEqualTo(1);
        assertThat(summary.alertsTriggered()).isEqualTo(1);
        verify(alertRepository, times(1)).findActiveAlertsWithUserAndProductByUserId(1L);
        verify(alertRepository, never()).findActiveAlertsWithUserAndProduct();

        // Immediate repeat call by the same user triggers per-user cooldown (429)
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.evaluateAlertsForUser(1L))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class)
                .hasMessageContaining("wait");
    }
}
