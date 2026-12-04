package com.comparehub.service;

import com.comparehub.dto.NormalizedProductOfferDto;
import com.comparehub.model.LaptopSpec;
import com.comparehub.model.Product;
import com.comparehub.model.SmartphoneSpec;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class RetailerProductMatcherTest {

    private final RetailerProductMatcher matcher = new RetailerProductMatcher();

    @Test
    void rejectsBrandOnlyMatch() {
        Product product = Product.builder().id(1L).name("Apple").brand("Apple").build();
        NormalizedProductOfferDto offer = NormalizedProductOfferDto.builder()
                .title("Apple iPhone 15 Pro (128GB)")
                .brand("Apple")
                .price(new BigDecimal("127990"))
                .build();

        RetailerProductMatcher.MatchResult result = matcher.match(product, offer);
        assertThat(result.matched()).isFalse();
    }

    @Test
    void rejectsVariantSuffixMismatch() {
        Product product = Product.builder().id(2L).name("Apple iPhone 15").brand("Apple").build();
        SmartphoneSpec spec = SmartphoneSpec.builder().model("iPhone 15").ram("6GB").storage("128GB").build();
        NormalizedProductOfferDto offer = NormalizedProductOfferDto.builder()
                .title("Apple iPhone 15 Pro (128GB) - Natural Titanium")
                .brand("Apple")
                .storage("128GB")
                .price(new BigDecimal("127990"))
                .build();

        RetailerProductMatcher.MatchResult result = matcher.match(product, spec, null, offer);
        assertThat(result.matched()).isFalse();
        assertThat(result.reason()).contains("pro");
    }

    @Test
    void rejectsRamAndStorageMismatch() {
        Product product = Product.builder().id(3L).name("Samsung Galaxy S24 Ultra").brand("Samsung").build();
        SmartphoneSpec spec = SmartphoneSpec.builder().model("Galaxy S24 Ultra").ram("12GB").storage("256GB").build();

        NormalizedProductOfferDto wrongStorage = NormalizedProductOfferDto.builder()
                .title("Samsung Galaxy S24 Ultra 5G (12GB RAM, 512GB)")
                .brand("Samsung")
                .price(new BigDecimal("139999"))
                .build();

        RetailerProductMatcher.MatchResult res = matcher.match(product, spec, null, wrongStorage);
        assertThat(res.matched()).isFalse();
        assertThat(res.reason()).contains("Storage variant mismatch");
    }

    @Test
    void rejectsLaptopProcessorMismatch() {
        Product product = Product.builder().id(4L).name("Apple MacBook Air 15 M3").brand("Apple").build();
        LaptopSpec spec = LaptopSpec.builder().model("MacBook Air").processorModel("Apple M3").ramGb(16).storageGb(512).build();

        NormalizedProductOfferDto wrongCpu = NormalizedProductOfferDto.builder()
                .title("Apple MacBook Air 15 M2 (16GB RAM, 512GB)")
                .brand("Apple")
                .price(new BigDecimal("114900"))
                .build();

        RetailerProductMatcher.MatchResult res = matcher.match(product, null, spec, wrongCpu);
        assertThat(res.matched()).isFalse();
        assertThat(res.reason()).contains("Processor mismatch");
    }

    @Test
    void acceptsExactBrandModelAndVariantMatch() {
        Product product = Product.builder().id(5L).name("Apple iPhone 15 Pro (128GB)").brand("Apple").build();
        SmartphoneSpec spec = SmartphoneSpec.builder().model("iPhone 15 Pro").ram("8GB").storage("128GB").build();

        NormalizedProductOfferDto exact = NormalizedProductOfferDto.builder()
                .title("Apple iPhone 15 Pro (128 GB) - Natural Titanium")
                .brand("Apple")
                .storage("128GB")
                .price(new BigDecimal("127990"))
                .build();

        RetailerProductMatcher.MatchResult res = matcher.match(product, spec, null, exact);
        assertThat(res.matched()).isTrue();
        assertThat(res.confidence()).isGreaterThanOrEqualTo(RetailerProductMatcher.MIN_MATCH_CONFIDENCE);
    }
}
