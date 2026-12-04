package com.comparehub.service;

import com.comparehub.dto.NormalizedProductOfferDto;
import com.comparehub.model.LaptopSpec;
import com.comparehub.model.MerchantOffer;
import com.comparehub.model.Product;
import com.comparehub.model.ProductPriceHistory;
import com.comparehub.model.SmartphoneSpec;
import com.comparehub.repository.MerchantOfferRepository;
import com.comparehub.repository.ProductPriceHistoryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Persists only retailer offers that pass product matching, INR currency validation,
 * URL/merchant verification, and provenance checks, and records verified price history.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VerifiedOfferPersistenceService {

    private static final long HISTORY_DEDUP_HOURS = 6L;

    private final MerchantOfferRepository merchantOfferRepository;
    private final ProductPriceHistoryRepository priceHistoryRepository;
    private final RetailerProductMatcher productMatcher;

    public record PersistenceSummary(int evaluated, int verifiedSaved, int rejected, int historyRecorded) {}

    @Transactional
    public PersistenceSummary persistVerifiedOffers(
            Product product,
            SmartphoneSpec smartphoneSpec,
            LaptopSpec laptopSpec,
            List<NormalizedProductOfferDto> candidateOffers
    ) {
        if (product == null || product.getId() == null || candidateOffers == null || candidateOffers.isEmpty()) {
            return new PersistenceSummary(0, 0, 0, 0);
        }

        int evaluated = 0;
        int verifiedSaved = 0;
        int rejected = 0;
        int historyRecorded = 0;

        for (NormalizedProductOfferDto dto : candidateOffers) {
            evaluated++;

            if (dto == null || !Boolean.TRUE.equals(dto.getLive())) {
                rejected++;
                continue;
            }
            if (!"INR".equalsIgnoreCase(dto.getCurrency())) {
                log.debug("Rejected offer for product {} due to non-INR currency: {}", product.getId(), dto.getCurrency());
                rejected++;
                continue;
            }
            if (dto.getPrice() == null || dto.getPrice().compareTo(BigDecimal.ZERO) <= 0) {
                rejected++;
                continue;
            }
            if (isDisallowedSource(dto.getDataSource())) {
                rejected++;
                continue;
            }

            RetailerProductMatcher.MatchResult matchResult = productMatcher.match(product, smartphoneSpec, laptopSpec, dto);
            if (!matchResult.matched()) {
                log.debug("Rejected offer '{}' for product '{}': {}", dto.getProductName(), product.getName(), matchResult.reason());
                rejected++;
                continue;
            }

            Instant verifiedAt = dto.getLastUpdated() != null ? dto.getLastUpdated() : Instant.now();
            MerchantOffer candidate = merchantOfferRepository
                    .findByProductIdAndMerchantIgnoreCase(product.getId(), dto.getMerchant())
                    .orElseGet(MerchantOffer::new);

            candidate.setProduct(product);
            candidate.setMerchant(dto.getMerchant());
            candidate.setPrice(dto.getPrice());
            candidate.setOriginalPrice(dto.getOriginalPrice());
            candidate.setProductUrl(dto.getProductUrl());
            if (dto.getInStock() != null) {
                candidate.setInStock(dto.getInStock());
            }
            if (dto.getRating() != null) {
                candidate.setRating(BigDecimal.valueOf(dto.getRating()));
            }
            candidate.setDeliveryText(dto.getDelivery());
            candidate.setDataSource(dto.getDataSource());
            candidate.setVerificationStatus("VERIFIED_LIVE");
            candidate.setIsVerified(true);
            candidate.setLastVerifiedAt(verifiedAt);
            candidate.setLastUpdated(verifiedAt);

            if (!OfferVerificationPolicy.isVerifiedLiveOffer(candidate)) {
                log.debug("Rejected offer '{}' after OfferVerificationPolicy check", dto.getProductName());
                rejected++;
                continue;
            }

            merchantOfferRepository.save(candidate);
            verifiedSaved++;

            if (recordPriceHistoryIfChanged(product, candidate, verifiedAt)) {
                historyRecorded++;
            }
        }

        return new PersistenceSummary(evaluated, verifiedSaved, rejected, historyRecorded);
    }

    private boolean recordPriceHistoryIfChanged(Product product, MerchantOffer offer, Instant recordedAt) {
        Optional<ProductPriceHistory> latestOpt =
                priceHistoryRepository.findTopByProductIdAndMerchantOrderByRecordedAtDesc(product.getId(), offer.getMerchant());

        if (latestOpt.isPresent()) {
            ProductPriceHistory latest = latestOpt.get();
            boolean samePrice = latest.getPrice() != null && latest.getPrice().compareTo(offer.getPrice()) == 0;
            boolean recent = latest.getRecordedAt() != null
                    && Duration.between(latest.getRecordedAt(), recordedAt).toHours() < HISTORY_DEDUP_HOURS;
            if (samePrice && recent) {
                return false;
            }
        }

        ProductPriceHistory history = ProductPriceHistory.builder()
                .product(product)
                .merchant(offer.getMerchant())
                .price(offer.getPrice())
                .currency("INR")
                .dataSource("VERIFIED_LIVE")
                .isLive(true)
                .provenance(offer.getDataSource())
                .recordedAt(recordedAt)
                .build();
        priceHistoryRepository.save(history);
        return true;
    }

    private static boolean isDisallowedSource(String dataSource) {
        if (dataSource == null || dataSource.isBlank()) return true;
        String upper = dataSource.trim().toUpperCase();
        return "DEMO".equals(upper) || "DEMO_CATALOG".equals(upper)
                || "DUMMYJSON".equals(upper) || "UNVERIFIED".equals(upper)
                || "SEEDED_LEGACY".equals(upper);
    }
}
