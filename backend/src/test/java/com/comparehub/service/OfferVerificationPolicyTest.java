package com.comparehub.service;

import com.comparehub.model.MerchantOffer;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;

class OfferVerificationPolicyTest {

    @Test
    void rejectsOpenCommerceAndDummyJsonOffers() {
        MerchantOffer openCommerce = MerchantOffer.builder()
                .merchant("OpenCommerce Live")
                .price(new BigDecimal("25049.17"))
                .productUrl("https://dummyjson.com/products/131")
                .isVerified(true)
                .verificationStatus("VERIFIED_LIVE")
                .lastVerifiedAt(Instant.now())
                .build();

        assertThat(OfferVerificationPolicy.isVerifiedLiveOffer(openCommerce)).isFalse();
        assertThat(OfferVerificationPolicy.isVerifiedOrStaleOffer(openCommerce)).isFalse();
        assertThat(OfferVerificationPolicy.classifyOffer(openCommerce)).isEqualTo("UNVERIFIED");
    }

    @Test
    void rejectsDemoCatalogAndStaleAndInvalidUrls() {
        MerchantOffer demo = MerchantOffer.builder()
                .merchant("Demo Catalog")
                .price(new BigDecimal("19999"))
                .productUrl("https://www.amazon.in/dp/B0DEMO")
                .verificationStatus("DEMO")
                .dataSource("DEMO_CATALOG")
                .isVerified(false)
                .build();
        assertThat(OfferVerificationPolicy.classifyOffer(demo)).isEqualTo("DEMO");
        assertThat(OfferVerificationPolicy.isVerifiedOrStaleOffer(demo)).isFalse();

        MerchantOffer stale = MerchantOffer.builder()
                .merchant("Amazon")
                .price(new BigDecimal("69999"))
                .productUrl("https://www.amazon.in/dp/B0TEST")
                .isVerified(true)
                .verificationStatus("VERIFIED_LIVE")
                .lastVerifiedAt(Instant.now().minus(72, ChronoUnit.HOURS))
                .build();
        assertThat(OfferVerificationPolicy.isVerifiedLiveOffer(stale)).isFalse();
        assertThat(OfferVerificationPolicy.isVerifiedOrStaleOffer(stale)).isTrue();
        assertThat(OfferVerificationPolicy.classifyOffer(stale)).isEqualTo("STALE");

        MerchantOffer googleSearch = MerchantOffer.builder()
                .merchant("Amazon")
                .price(new BigDecimal("69999"))
                .productUrl("https://www.google.com/search?q=iphone+16")
                .isVerified(true)
                .verificationStatus("VERIFIED_LIVE")
                .lastVerifiedAt(Instant.now())
                .build();
        assertThat(OfferVerificationPolicy.isVerifiedLiveOffer(googleSearch)).isFalse();

        MerchantOffer homepageOnly = MerchantOffer.builder()
                .merchant("Amazon")
                .price(new BigDecimal("69999"))
                .productUrl("https://www.amazon.in/")
                .isVerified(true)
                .verificationStatus("VERIFIED_LIVE")
                .lastVerifiedAt(Instant.now())
                .build();
        assertThat(OfferVerificationPolicy.isVerifiedLiveOffer(homepageOnly)).isFalse();
    }

    @Test
    void acceptsFreshVerifiedRetailerProductUrl() {
        MerchantOffer valid = MerchantOffer.builder()
                .merchant("Amazon")
                .price(new BigDecimal("79900"))
                .productUrl("https://www.amazon.in/dp/B0CHX1W1XY")
                .isVerified(true)
                .verificationStatus("VERIFIED_LIVE")
                .dataSource("AMAZON_PAAPI")
                .lastVerifiedAt(Instant.now())
                .build();

        assertThat(OfferVerificationPolicy.isVerifiedLiveOffer(valid)).isTrue();
        assertThat(OfferVerificationPolicy.isVerifiedOrStaleOffer(valid)).isTrue();
        assertThat(OfferVerificationPolicy.classifyOffer(valid)).isEqualTo("VERIFIED_LIVE");
    }
}
