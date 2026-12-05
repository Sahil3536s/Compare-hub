package com.comparehub.service;

import com.comparehub.dto.NormalizedProductOfferDto;
import com.comparehub.model.*;
import com.comparehub.notification.channel.EmailNotificationChannel;
import com.comparehub.provider.ProductProvider;
import com.comparehub.provider.impl.AmazonProductProvider;
import com.comparehub.provider.impl.FlipkartProductProvider;
import com.comparehub.repository.MerchantOfferRepository;
import com.comparehub.repository.PriceAlertEventRepository;
import com.comparehub.repository.PriceAlertRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

/**
 * Automated background price-monitoring service for CompareHub Price Alerts.
 * Groups enabled alerts by product, queries only live configured retailer providers,
 * evaluates only fresh VERIFIED_LIVE offers, prevents duplicate triggers/executions,
 * and delegates confirmed alerts to AlertNotificationDispatcher.
 */
@Slf4j
@Service
public class PriceAlertMonitoringService {

    private final PriceAlertRepository priceAlertRepository;
    private final MerchantOfferRepository merchantOfferRepository;
    private final PriceAlertEventRepository eventRepository;
    private final VerifiedOfferPersistenceService verifiedOfferPersistenceService;
    private final AlertNotificationDispatcher notificationDispatcher;
    private final EmailNotificationChannel emailNotificationChannel;
    private final List<ProductProvider> productProviders;

    private final AtomicBoolean jobRunning = new AtomicBoolean(false);
    private final Map<Long, Instant> userLastCheckAt = new ConcurrentHashMap<>();
    private volatile Instant lastCycleCompletedAt;

    @Value("${app.alerts.monitoring.enabled:true}")
    private boolean monitoringEnabled = true;

    @Value("${app.alerts.monitoring.cron:0 */15 * * * *}")
    private String cronExpression = "0 */15 * * * *";

    @Value("${app.alerts.monitoring.provider-cooldown-ms:1200}")
    private long providerCooldownMs = 1200L;

    @Value("${app.alerts.monitoring.user-check-cooldown-seconds:60}")
    private long userCheckCooldownSeconds = 60L;

    @Value("${app.notifications.email.enabled:false}")
    private boolean emailConfigEnabled = false;

    @Autowired
    public PriceAlertMonitoringService(
            PriceAlertRepository priceAlertRepository,
            MerchantOfferRepository merchantOfferRepository,
            PriceAlertEventRepository eventRepository,
            VerifiedOfferPersistenceService verifiedOfferPersistenceService,
            AlertNotificationDispatcher notificationDispatcher,
            @Autowired(required = false) EmailNotificationChannel emailNotificationChannel,
            List<ProductProvider> productProviders
    ) {
        this.priceAlertRepository = priceAlertRepository;
        this.merchantOfferRepository = merchantOfferRepository;
        this.eventRepository = eventRepository;
        this.verifiedOfferPersistenceService = verifiedOfferPersistenceService;
        this.notificationDispatcher = notificationDispatcher;
        this.emailNotificationChannel = emailNotificationChannel;
        this.productProviders = productProviders != null ? productProviders : List.of();
    }

    public record MonitorRunSummary(
            boolean executed,
            boolean skippedOverlap,
            int activeAlertsCount,
            int productsEvaluated,
            int liveProvidersQueried,
            int alertsTriggered,
            int notificationsSent,
            int duplicateSuppressed,
            int providerErrors,
            String statusMessage,
            Instant completedAt
    ) {}

    public record MonitorStatus(
            boolean monitoringEnabled,
            String cronExpression,
            boolean liveRetailerAvailable,
            List<String> configuredProviders,
            String blockerMessage,
            boolean emailDeliveryConfigured,
            Instant lastCheckedAt
    ) {}

    @Scheduled(cron = "${app.alerts.monitoring.cron:0 */15 * * * *}")
    public MonitorRunSummary runScheduledMonitoringCycle() {
        if (!monitoringEnabled) {
            return new MonitorRunSummary(false, false, 0, 0, 0, 0, 0, 0, 0,
                    "Automated alert monitoring is disabled by configuration.", lastCycleCompletedAt);
        }
        return evaluateActiveAlerts();
    }

    /**
     * User-scoped manual monitoring trigger with per-user cooldown.
     * Never evaluates or modifies alerts belonging to other users.
     */
    public MonitorRunSummary evaluateAlertsForUser(Long userId) {
        if (userId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required.");
        }
        Instant now = Instant.now();
        Instant lastRun = userLastCheckAt.get(userId);
        if (lastRun != null && userCheckCooldownSeconds > 0
                && Duration.between(lastRun, now).getSeconds() < userCheckCooldownSeconds) {
            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "Please wait before requesting another manual price check for your alerts."
            );
        }

        userLastCheckAt.put(userId, now);
        List<PriceAlert> userAlerts = priceAlertRepository.findActiveAlertsWithUserAndProductByUserId(userId);
        if (userAlerts == null || userAlerts.isEmpty()) {
            return new MonitorRunSummary(true, false, 0, 0, 0, 0, 0, 0, 0,
                    "No enabled price alerts to evaluate for your account.", Instant.now());
        }
        return evaluateAlertList(userAlerts, false);
    }

    public MonitorRunSummary evaluateActiveAlerts() {
        if (!jobRunning.compareAndSet(false, true)) {
            log.warn("Skipping overlapping PriceAlertMonitoringService run while previous job is active.");
            return new MonitorRunSummary(false, true, 0, 0, 0, 0, 0, 0, 0,
                    "Skipped: previous monitoring execution still in progress.", lastCycleCompletedAt);
        }

        try {
            List<PriceAlert> activeAlerts = priceAlertRepository.findActiveAlertsWithUserAndProduct();
            if (activeAlerts == null || activeAlerts.isEmpty()) {
                lastCycleCompletedAt = Instant.now();
                return new MonitorRunSummary(true, false, 0, 0, 0, 0, 0, 0, 0,
                        "No enabled price alerts to evaluate.", lastCycleCompletedAt);
            }
            return evaluateAlertList(activeAlerts, true);
        } finally {
            jobRunning.set(false);
        }
    }

    private MonitorRunSummary evaluateAlertList(List<PriceAlert> activeAlerts, boolean updateGlobalLastChecked) {
        List<ProductProvider> liveProviders = getConfiguredLiveProviders();
        Map<Long, List<PriceAlert>> alertsByProduct = activeAlerts.stream()
                .collect(Collectors.groupingBy(a -> a.getProduct().getId(), LinkedHashMap::new, Collectors.toList()));

        int alertsTriggered = 0;
        int notificationsSent = 0;
        int duplicateSuppressed = 0;
        int providerErrors = 0;
        int liveQueriesCount = 0;

        Instant now = Instant.now();
        boolean firstProductQuery = true;

        for (Map.Entry<Long, List<PriceAlert>> entry : alertsByProduct.entrySet()) {
            Long productId = entry.getKey();
            List<PriceAlert> productAlerts = entry.getValue();
            Product product = productAlerts.get(0).getProduct();

            if (!liveProviders.isEmpty()) {
                if (!firstProductQuery && providerCooldownMs > 0) {
                    sleepQuietly(providerCooldownMs);
                }
                firstProductQuery = false;

                for (ProductProvider provider : liveProviders) {
                    liveQueriesCount++;
                    try {
                        List<NormalizedProductOfferDto> fetched = fetchWithRetry(provider, product.getName());
                        if (!fetched.isEmpty()) {
                            verifiedOfferPersistenceService.persistVerifiedOffers(
                                    product, product.getSmartphoneSpec(), product.getLaptopSpec(), fetched);
                        }
                    } catch (Exception ex) {
                        providerErrors++;
                        log.warn("Provider '{}' failed while checking product {}: {}",
                                provider.getProviderName(), productId, ex.getMessage());
                    }
                }
            }

            // Evaluate strictly from fresh VERIFIED_LIVE offers (never STALE, DEMO, or UNVERIFIED)
            List<MerchantOffer> freshVerifiedOffers = merchantOfferRepository.findByProductIdOrderByPriceAsc(productId)
                    .stream()
                    .filter(OfferVerificationPolicy::isVerifiedLiveOffer)
                    .sorted(Comparator.comparing(MerchantOffer::getPrice))
                    .collect(Collectors.toList());

            for (PriceAlert alert : productAlerts) {
                alert.setLastCheckedAt(now);

                Optional<MerchantOffer> matchingOffer = selectBestOfferForAlert(alert, freshVerifiedOffers);
                if (matchingOffer.isEmpty()) {
                    saveEvent(alert, product, "NO_VERIFIED_OFFERS", null, null, null, null,
                            liveProviders.isEmpty() ? "PROVIDER_UNAVAILABLE" : "NO_LIVE_OFFERS",
                            liveProviders.isEmpty()
                                    ? "No authorized live Indian retailer credentials configured."
                                    : "No fresh VERIFIED_LIVE offer available for evaluation.");
                    priceAlertRepository.save(alert);
                    continue;
                }

                MerchantOffer bestOffer = matchingOffer.get();
                BigDecimal observedPrice = bestOffer.getPrice();
                alert.setLastCheckedPrice(observedPrice);

                if (observedPrice.compareTo(alert.getTargetPrice()) <= 0) {
                    boolean duplicateSamePrice = alert.getLastNotifiedPrice() != null
                            && alert.getLastNotifiedPrice().compareTo(observedPrice) == 0
                            && "SENT".equalsIgnoreCase(alert.getNotificationStatus());

                    if (duplicateSamePrice) {
                        duplicateSuppressed++;
                        alert.setAlertStatus("TRIGGERED");
                        saveEvent(alert, product, "TRIGGERED", observedPrice, bestOffer.getMerchant(),
                                bestOffer.getProductUrl(), "EMAIL", "DUPLICATE_SUPPRESSED",
                                "Duplicate notification suppressed for unchanged target price ₹" + observedPrice);
                        priceAlertRepository.save(alert);
                        continue;
                    }

                    alertsTriggered++;
                    alert.setAlertStatus("TRIGGERED");
                    alert.setTriggeredAt(now);
                    alert.setTriggeredPrice(observedPrice);
                    alert.setTriggeredMerchant(bestOffer.getMerchant());
                    alert.setTriggeredProductUrl(bestOffer.getProductUrl());

                    saveEvent(alert, product, "TRIGGERED", observedPrice, bestOffer.getMerchant(),
                            bestOffer.getProductUrl(), null, "EVALUATED",
                            String.format("Price ₹%s reached target ₹%s on %s",
                                    observedPrice.stripTrailingZeros().toPlainString(),
                                    alert.getTargetPrice().stripTrailingZeros().toPlainString(),
                                    bestOffer.getMerchant()));

                    AlertNotificationDispatcher.DeliveryResult delivery =
                            notificationDispatcher.dispatchPriceDrop(alert, bestOffer);
                    alert.setNotificationStatus(delivery.status());

                    if ("SENT".equals(delivery.status())) {
                        notificationsSent++;
                        alert.setLastNotifiedPrice(observedPrice);
                        alert.setLastNotifiedAt(now);
                        alert.setNotificationError(null);
                    } else {
                        alert.setNotificationError(delivery.message());
                    }
                } else {
                    alert.setAlertStatus("ACTIVE");
                    saveEvent(alert, product, "CHECKED_ABOVE_TARGET", observedPrice, bestOffer.getMerchant(),
                            bestOffer.getProductUrl(), null, "ABOVE_TARGET",
                            String.format("Current verified price ₹%s is above target ₹%s",
                                    observedPrice.stripTrailingZeros().toPlainString(),
                                    alert.getTargetPrice().stripTrailingZeros().toPlainString()));
                }

                priceAlertRepository.save(alert);
            }
        }

        Instant completedAt = Instant.now();
        if (updateGlobalLastChecked) {
            lastCycleCompletedAt = completedAt;
        }
        String msg = liveProviders.isEmpty()
                ? "Evaluated alerts against stored offers; no live retailer API credentials configured."
                : "Completed monitoring cycle.";

        return new MonitorRunSummary(
                true,
                false,
                activeAlerts.size(),
                alertsByProduct.size(),
                liveQueriesCount,
                alertsTriggered,
                notificationsSent,
                duplicateSuppressed,
                providerErrors,
                msg,
                completedAt
        );
    }

    public MonitorStatus getMonitorStatus() {
        List<String> configured = getConfiguredLiveProviders().stream()
                .map(ProductProvider::getProviderName)
                .collect(Collectors.toList());
        boolean liveAvailable = !configured.isEmpty();
        String blocker = liveAvailable
                ? null
                : "Live Indian retailer feeds unavailable: configure AMAZON_CREDENTIAL_ID, AMAZON_CREDENTIAL_SECRET, and AMAZON_PARTNER_TAG to enable live monitoring.";
        boolean emailReady = emailNotificationChannel != null
                ? emailNotificationChannel.isEnabled()
                : emailConfigEnabled;
        return new MonitorStatus(
                monitoringEnabled,
                cronExpression,
                liveAvailable,
                configured,
                blocker,
                emailReady,
                lastCycleCompletedAt
        );
    }

    private List<ProductProvider> getConfiguredLiveProviders() {
        List<ProductProvider> active = new ArrayList<>();
        for (ProductProvider p : productProviders) {
            if (p instanceof AmazonProductProvider amazon && amazon.isLiveMode()) {
                active.add(amazon);
            } else if (p instanceof FlipkartProductProvider flipkart && flipkart.isEnabled() && flipkart.isLiveMode()) {
                active.add(flipkart);
            }
        }
        return active;
    }

    private List<NormalizedProductOfferDto> fetchWithRetry(ProductProvider provider, String query) {
        try {
            return provider.searchProducts(query, 1, 5);
        } catch (Exception firstEx) {
            sleepQuietly(300L);
            return provider.searchProducts(query, 1, 5);
        }
    }

    private Optional<MerchantOffer> selectBestOfferForAlert(PriceAlert alert, List<MerchantOffer> verifiedOffers) {
        if (verifiedOffers.isEmpty()) return Optional.empty();
        if (alert.getPreferredMerchant() != null && !alert.getPreferredMerchant().isBlank()) {
            Optional<MerchantOffer> preferred = verifiedOffers.stream()
                    .filter(o -> alert.getPreferredMerchant().equalsIgnoreCase(o.getMerchant()))
                    .findFirst();
            if (preferred.isPresent()) return preferred;
        }
        return Optional.of(verifiedOffers.get(0));
    }

    private void saveEvent(
            PriceAlert alert,
            Product product,
            String eventType,
            BigDecimal observedPrice,
            String merchant,
            String productUrl,
            String channel,
            String deliveryStatus,
            String message
    ) {
        if (eventRepository == null) return;
        eventRepository.save(PriceAlertEvent.builder()
                .alert(alert)
                .product(product)
                .eventType(eventType)
                .observedPrice(observedPrice)
                .merchant(merchant)
                .productUrl(productUrl)
                .channel(channel)
                .deliveryStatus(deliveryStatus)
                .message(message)
                .createdAt(Instant.now())
                .build());
    }

    private static void sleepQuietly(long ms) {
        if (ms <= 0) return;
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }
}
