package com.comparehub.provider.impl;

import com.comparehub.dto.NormalizedProductOfferDto;
import com.comparehub.provider.ProductProvider;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Component
public class AmazonProductProvider implements ProductProvider {

    @Value("${app.providers.amazon.enabled:true}")
    private boolean enabled;

    @Value("${app.providers.amazon.demo-mode:false}")
    private boolean demoMode;

    @Value("${app.providers.amazon.api-key:}")
    private String apiKey;

    @Value("${app.providers.amazon.api-url:https://api.amazon.com/affiliate/v1}")
    private String apiUrl;

    private static final List<NormalizedProductOfferDto> MOCK_CATALOG = List.of(
            NormalizedProductOfferDto.builder()
                    .productName("Apple iPhone 15 Pro (128 GB) - Natural Titanium")
                    .merchant("Amazon")
                    .price(new BigDecimal("127990.00"))
                    .originalPrice(new BigDecimal("134900.00"))
                    .currency("INR")
                    .rating(4.8)
                    .delivery("Free Prime Next-Day Delivery")
                    .imageUrl("https://images.unsplash.com/photo-1695048133142-1a20484d2569?w=600")
                    .productUrl("https://www.amazon.in/dp/B0CHX1W1XY")
                    .inStock(true)
                    .brand("Apple")
                    .category("Smartphones")
                    .dataSource("DEMO")
                    .live(false)
                    .provenance("DEMO_DATA")
                    .build(),
            NormalizedProductOfferDto.builder()
                    .productName("Sony WH-1000XM5 Wireless Noise Cancelling Headphones - Black")
                    .merchant("Amazon")
                    .price(new BigDecimal("27990.00"))
                    .originalPrice(new BigDecimal("34990.00"))
                    .currency("INR")
                    .rating(4.9)
                    .delivery("Free 2-Day Shipping")
                    .imageUrl("https://images.unsplash.com/photo-1546435770-a3e426bf472b?w=600")
                    .productUrl("https://www.amazon.in/dp/B09XS7JWHH")
                    .inStock(true)
                    .brand("Sony")
                    .category("Audio & Headphones")
                    .dataSource("DEMO")
                    .live(false)
                    .provenance("DEMO_DATA")
                    .build(),
            NormalizedProductOfferDto.builder()
                    .productName("Apple MacBook Air 15-inch M3 Chip (16GB RAM, 512GB SSD) - Starlight")
                    .merchant("Amazon")
                    .price(new BigDecimal("144900.00"))
                    .originalPrice(new BigDecimal("154900.00"))
                    .currency("INR")
                    .rating(4.9)
                    .delivery("Free Delivery Tomorrow")
                    .imageUrl("https://images.unsplash.com/photo-1517336714731-489689fd1ca8?w=600")
                    .productUrl("https://www.amazon.in/dp/B0CX23V64H")
                    .inStock(true)
                    .brand("Apple")
                    .category("Laptops & Computers")
                    .dataSource("DEMO")
                    .live(false)
                    .provenance("DEMO_DATA")
                    .build(),
            NormalizedProductOfferDto.builder()
                    .productName("Samsung Galaxy S24 Ultra 5G (12GB RAM, 256GB Titanium Gray)")
                    .merchant("Amazon")
                    .price(new BigDecimal("121999.00"))
                    .originalPrice(new BigDecimal("129999.00"))
                    .currency("INR")
                    .rating(4.7)
                    .delivery("Free Prime Delivery")
                    .imageUrl("https://images.unsplash.com/photo-1610945265064-0e34e5519bbf?w=600")
                    .productUrl("https://www.amazon.in/dp/B0CS5X828N")
                    .inStock(true)
                    .brand("Samsung")
                    .category("Smartphones")
                    .dataSource("DEMO")
                    .live(false)
                    .provenance("DEMO_DATA")
                    .build(),
            NormalizedProductOfferDto.builder()
                    .productName("Sony PlayStation 5 Slim Console (Digital Edition)")
                    .merchant("Amazon")
                    .price(new BigDecimal("42990.00"))
                    .originalPrice(new BigDecimal("44990.00"))
                    .currency("INR")
                    .rating(4.9)
                    .delivery("Free Delivery in 2 Days")
                    .imageUrl("https://images.unsplash.com/photo-1606813907291-d86efa9b94db?w=600")
                    .productUrl("https://www.amazon.in/dp/B0CL5KNB9M")
                    .inStock(true)
                    .brand("Sony")
                    .category("Gaming & Consoles")
                    .dataSource("DEMO")
                    .live(false)
                    .provenance("DEMO_DATA")
                    .build(),
            NormalizedProductOfferDto.builder()
                    .productName("Apple Watch Series 9 GPS 45mm Midnight Aluminum Case")
                    .merchant("Amazon")
                    .price(new BigDecimal("39990.00"))
                    .originalPrice(new BigDecimal("44900.00"))
                    .currency("INR")
                    .rating(4.8)
                    .delivery("Free Prime Next-Day Delivery")
                    .imageUrl("https://images.unsplash.com/photo-1579586337278-3befd40fd17a?w=600")
                    .productUrl("https://www.amazon.in/dp/B0CHX9Z9QW")
                    .inStock(true)
                    .brand("Apple")
                    .category("Smart Watches & Wearables")
                    .dataSource("DEMO")
                    .live(false)
                    .provenance("DEMO_DATA")
                    .build()
    );

    @Override
    public String getProviderName() {
        return "Amazon";
    }

    public boolean isEnabled() {
        return enabled;
    }

    public boolean isLiveMode() {
        return apiKey != null && !apiKey.isBlank();
    }

    @Override
    public List<NormalizedProductOfferDto> searchProducts(String query) {
        return searchProducts(query, 1, 20);
    }

    @Override
    @CircuitBreaker(name = "amazon", fallbackMethod = "fallbackSearch")
    @Retry(name = "amazon", fallbackMethod = "fallbackSearch")
    public List<NormalizedProductOfferDto> searchProducts(String query, int page, int pageSize) {
        if (!enabled) {
            return new ArrayList<>();
        }

        if (demoMode) {
            log.info("Amazon provider running in DEMO mode. Returning labelled sample data.");
            return queryMockCatalog(query, page, pageSize);
        }

        // Real marketplace API integration requires authorized credentials and implementation.
        log.warn("Amazon live product search is unavailable: authorized API integration is not configured.");
        return List.of();
    }
    public List<NormalizedProductOfferDto> fallbackSearch(String query, Throwable throwable) {
        return fallbackSearch(query, 1, 20, throwable);
    }

    public List<NormalizedProductOfferDto> fallbackSearch(String query, int page, int pageSize, Throwable throwable) {
        log.warn("Amazon provider failed; refusing to return stale mock prices: {}", throwable.getMessage());
        return List.of();
    }

    private List<NormalizedProductOfferDto> queryMockCatalog(String query, int page, int pageSize) {
        List<NormalizedProductOfferDto> pool = (query == null || query.isBlank())
                ? new ArrayList<>(MOCK_CATALOG)
                : MOCK_CATALOG.stream()
                        .filter(p -> p.getProductName().toLowerCase().contains(query.trim().toLowerCase())
                                || p.getBrand().toLowerCase().contains(query.trim().toLowerCase())
                                || p.getCategory().toLowerCase().contains(query.trim().toLowerCase()))
                        .collect(Collectors.toList());

        int limit = Math.max(1, pageSize);
        int skip = Math.max(0, (page - 1) * limit);

        return pool.stream()
                .skip(skip)
                .limit(limit)
                .map(this::enrichWithAttributes)
                .collect(Collectors.toList());
    }

    private NormalizedProductOfferDto enrichWithAttributes(NormalizedProductOfferDto offer) {
        if (offer.getAttributes() == null || offer.getAttributes().isEmpty()) {
            java.util.Map<String, String> attrs = new java.util.LinkedHashMap<>();
            if (offer.getBrand() != null) attrs.put("Brand", offer.getBrand());
            if (offer.getCategory() != null) attrs.put("Category", offer.getCategory());
            offer.setAttributes(attrs);
        }
        return offer;
    }
}
