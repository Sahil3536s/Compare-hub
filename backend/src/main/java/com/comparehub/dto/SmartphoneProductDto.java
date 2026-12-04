package com.comparehub.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SmartphoneProductDto {

    private Long id;
    private String name;
    private String brand;
    private String category;
    private String imageUrl;

    private SmartphoneSpecDto specs;

    // Offer / Price summary — null when catalogue-only (no verified offers)
    private BigDecimal lowestVerifiedPrice;
    private BigDecimal highestVerifiedPrice;
    private String cheapestMerchant;
    private String cheapestProductUrl;
    private String priceFreshnessStatus; // VERIFIED_LIVE | STALE | UNAVAILABLE
    private java.time.Instant lastVerifiedAt;
    private int verifiedOfferCount;
    private boolean catalogueOnly;

    @Builder.Default
    private List<NormalizedProductOfferDto> offers = new ArrayList<>();

    @Builder.Default
    private java.util.Map<String, String> externalRetailerLinks = new java.util.LinkedHashMap<>();

    // Recommendation metadata (populated in recommendations endpoint)
    private Double recommendationScore;
    private List<String> recommendationReasons;
}
