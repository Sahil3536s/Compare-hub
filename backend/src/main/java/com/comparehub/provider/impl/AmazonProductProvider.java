package com.comparehub.provider.impl;

import com.comparehub.dto.NormalizedProductOfferDto;
import com.comparehub.provider.ProductProvider;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Amazon India retailer provider implementing the Amazon Creators API (OAuth 2.0 + SearchItems)
 * integration boundary for marketplace {@code www.amazon.in}.
 * <p>
 * Never returns mock or fabricated prices when credentials are missing or API requests fail.
 */
@Slf4j
@Component
public class AmazonProductProvider implements ProductProvider {

    public static final String DATA_SOURCE = "AMAZON_CREATORS_API";
    private static final String MARKETPLACE_INDIA = "www.amazon.in";

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    @Value("${app.providers.amazon.enabled:true}")
    private boolean enabled = true;

    @Value("${app.providers.amazon.credential-id:}")
    private String credentialId = "";

    @Value("${app.providers.amazon.credential-secret:}")
    private String credentialSecret = "";

    @Value("${app.providers.amazon.partner-tag:}")
    private String partnerTag = "";

    @Value("${app.providers.amazon.token-url:https://creatorsapi.amazon/auth/o2/token}")
    private String tokenUrl = "https://creatorsapi.amazon/auth/o2/token";

    @Value("${app.providers.amazon.api-url:https://creatorsapi.amazon/catalog/v1/searchItems}")
    private String apiUrl = "https://creatorsapi.amazon/catalog/v1/searchItems";

    @Value("${app.providers.amazon.min-interval-ms:1100}")
    private long minIntervalMs = 1100L;

    private volatile String cachedAccessToken;
    private volatile Instant tokenExpiresAt = Instant.EPOCH;
    private long lastRequestAtMs = 0L;

    public AmazonProductProvider() {
        this.restClient = null;
        this.objectMapper = new ObjectMapper();
    }

    @Autowired
    public AmazonProductProvider(RestClient restClient, ObjectMapper objectMapper) {
        this.restClient = restClient;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
    }

    /**
     * Package-private constructor for unit tests verifying credentials, rate limiting, and response parsing.
     */
    AmazonProductProvider(
            RestClient restClient,
            ObjectMapper objectMapper,
            boolean enabled,
            String credentialId,
            String credentialSecret,
            String partnerTag,
            String tokenUrl,
            String apiUrl,
            long minIntervalMs
    ) {
        this.restClient = restClient;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
        this.enabled = enabled;
        this.credentialId = credentialId;
        this.credentialSecret = credentialSecret;
        this.partnerTag = partnerTag;
        this.tokenUrl = tokenUrl;
        this.apiUrl = apiUrl;
        this.minIntervalMs = minIntervalMs;
    }

    @Override
    public String getProviderName() {
        return "Amazon";
    }

    public boolean isEnabled() {
        return enabled;
    }

    public boolean isLiveMode() {
        return enabled
                && hasText(credentialId)
                && hasText(credentialSecret)
                && hasText(partnerTag);
    }

    @Override
    public List<NormalizedProductOfferDto> searchProducts(String query) {
        return searchProducts(query, 1, 10);
    }

    @Override
    @CircuitBreaker(name = "amazon", fallbackMethod = "fallbackSearch")
    @Retry(name = "amazon", fallbackMethod = "fallbackSearch")
    public List<NormalizedProductOfferDto> searchProducts(String query, int page, int pageSize) {
        if (!enabled || query == null || query.isBlank()) {
            return List.of();
        }
        if (!isLiveMode()) {
            log.warn("Amazon India live pricing blocked: missing AMAZON_CREDENTIAL_ID, AMAZON_CREDENTIAL_SECRET, or AMAZON_PARTNER_TAG.");
            return List.of();
        }
        if (restClient == null) {
            log.warn("Amazon India live pricing unavailable: RestClient is not initialized.");
            return List.of();
        }

        try {
            String token = getOrRefreshAccessToken();
            if (!hasText(token)) {
                log.warn("Amazon Creators API OAuth token acquisition failed; returning empty results.");
                return List.of();
            }

            enforceRateLimit();

            int itemCount = Math.max(1, Math.min(pageSize, 10));
            int itemPage = Math.max(1, Math.min(page, 10));

            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("keywords", query.trim());
            payload.put("partnerTag", partnerTag.trim());
            payload.put("marketplace", MARKETPLACE_INDIA);
            payload.put("itemCount", itemCount);
            payload.put("itemPage", itemPage);
            payload.put("resources", List.of(
                    "ItemInfo.Title",
                    "ItemInfo.ByLineInfo",
                    "ItemInfo.ManufactureInfo",
                    "Images.Primary.Large",
                    "OffersV2.Listings.Price",
                    "OffersV2.Listings.Availability"
            ));

            String responseJson = restClient.post()
                    .uri(apiUrl)
                    .header("Authorization", "Bearer " + token)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .body(String.class);

            return parseSearchItemsResponse(responseJson, Instant.now());
        } catch (Exception ex) {
            log.warn("Amazon Creators API search failed for '{}': {}", query, ex.getMessage());
            return List.of();
        }
    }

    public List<NormalizedProductOfferDto> fallbackSearch(String query, Throwable throwable) {
        return fallbackSearch(query, 1, 10, throwable);
    }

    public List<NormalizedProductOfferDto> fallbackSearch(String query, int page, int pageSize, Throwable throwable) {
        log.warn("Amazon provider fallback invoked; refusing to return mock prices: {}",
                throwable != null ? throwable.getMessage() : "unknown error");
        return List.of();
    }

    String getOrRefreshAccessToken() {
        Instant now = Instant.now();
        if (hasText(cachedAccessToken) && tokenExpiresAt.isAfter(now.plusSeconds(60))) {
            return cachedAccessToken;
        }
        synchronized (this) {
            now = Instant.now();
            if (hasText(cachedAccessToken) && tokenExpiresAt.isAfter(now.plusSeconds(60))) {
                return cachedAccessToken;
            }
            MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
            form.add("grant_type", "client_credentials");
            form.add("client_id", credentialId.trim());
            form.add("client_secret", credentialSecret.trim());
            form.add("scope", "creatorsapi/default");

            String tokenJson = restClient.post()
                    .uri(tokenUrl)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(String.class);

            if (!hasText(tokenJson)) {
                return null;
            }
            try {
                JsonNode node = objectMapper.readTree(tokenJson);
                String accessToken = node.path("access_token").asText(null);
                long expiresIn = node.path("expires_in").asLong(3600L);
                if (!hasText(accessToken)) {
                    return null;
                }
                this.cachedAccessToken = accessToken;
                this.tokenExpiresAt = Instant.now().plusSeconds(Math.max(120L, expiresIn));
                return accessToken;
            } catch (Exception e) {
                log.warn("Failed to parse Amazon Creators API OAuth token response: {}", e.getMessage());
                return null;
            }
        }
    }

    List<NormalizedProductOfferDto> parseSearchItemsResponse(String responseJson, Instant fetchedAt) {
        if (!hasText(responseJson)) {
            return List.of();
        }
        List<NormalizedProductOfferDto> offers = new ArrayList<>();
        try {
            JsonNode root = objectMapper.readTree(responseJson);
            JsonNode items = root.path("searchResult").path("items");
            if (items.isMissingNode() || !items.isArray()) {
                items = root.path("ItemsResult").path("Items");
            }
            if (!items.isArray()) {
                return List.of();
            }

            Instant ts = fetchedAt != null ? fetchedAt : Instant.now();
            for (JsonNode item : items) {
                String asin = textOrNull(item, "asin", "ASIN");
                String detailUrl = textOrNull(item, "detailPageURL", "DetailPageURL");
                String title = firstNonBlank(
                        item.path("itemInfo").path("title").path("displayValue").asText(null),
                        item.path("ItemInfo").path("Title").path("DisplayValue").asText(null)
                );
                String brand = firstNonBlank(
                        item.path("itemInfo").path("byLineInfo").path("brand").path("displayValue").asText(null),
                        item.path("ItemInfo").path("ByLineInfo").path("Brand").path("DisplayValue").asText(null)
                );
                String modelNumber = firstNonBlank(
                        item.path("itemInfo").path("manufactureInfo").path("model").path("displayValue").asText(null),
                        item.path("ItemInfo").path("ManufactureInfo").path("Model").path("DisplayValue").asText(null)
                );
                String imageUrl = firstNonBlank(
                        item.path("images").path("primary").path("large").path("url").asText(null),
                        item.path("Images").path("Primary").path("Large").path("URL").asText(null)
                );

                JsonNode listing = firstListing(item);
                if (listing == null) {
                    continue;
                }

                JsonNode money = listing.path("price").path("money");
                if (money.isMissingNode()) {
                    money = listing.path("Price");
                }
                BigDecimal amount = parseDecimal(money.path("amount"), money.path("Amount"));
                String currency = firstNonBlank(
                        money.path("currency").asText(null),
                        money.path("Currency").asText(null)
                );

                if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
                    continue;
                }
                if (!"INR".equalsIgnoreCase(currency)) {
                    log.debug("Skipping non-INR Amazon listing {} ({}): {}", asin, currency, title);
                    continue;
                }
                if (!hasText(detailUrl) || !hasText(title)) {
                    continue;
                }

                Boolean inStock = parseAvailabilityOnlyIfSupplied(listing);

                offers.add(NormalizedProductOfferDto.builder()
                        .externalProductId(asin)
                        .productName(title)
                        .title(title)
                        .merchant("Amazon")
                        .provider("Amazon")
                        .dataSource(DATA_SOURCE)
                        .live(true)
                        .price(amount)
                        .currentPrice(amount)
                        .currency("INR")
                        .productUrl(detailUrl)
                        .imageUrl(imageUrl)
                        .brand(brand)
                        .modelNumber(modelNumber)
                        .inStock(inStock)
                        .availability(inStock)
                        .lastUpdated(ts)
                        .build());
            }
        } catch (Exception e) {
            log.warn("Failed to parse Amazon Creators API response: {}", e.getMessage());
            return List.of();
        }
        return offers;
    }

    private synchronized void enforceRateLimit() {
        if (minIntervalMs <= 0) return;
        long now = System.currentTimeMillis();
        long waitMs = (lastRequestAtMs + minIntervalMs) - now;
        if (waitMs > 0) {
            try {
                Thread.sleep(waitMs);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            }
        }
        lastRequestAtMs = System.currentTimeMillis();
    }

    private static JsonNode firstListing(JsonNode item) {
        JsonNode v2 = item.path("offersV2").path("listings");
        if (v2.isArray() && !v2.isEmpty()) return v2.get(0);
        JsonNode v2Cap = item.path("OffersV2").path("Listings");
        if (v2Cap.isArray() && !v2Cap.isEmpty()) return v2Cap.get(0);
        JsonNode v1 = item.path("Offers").path("Listings");
        if (v1.isArray() && !v1.isEmpty()) return v1.get(0);
        return null;
    }

    private static Boolean parseAvailabilityOnlyIfSupplied(JsonNode listing) {
        String type = firstNonBlank(
                listing.path("availability").path("type").asText(null),
                listing.path("Availability").path("Type").asText(null)
        );
        if (!hasText(type)) {
            return null;
        }
        if ("Now".equalsIgnoreCase(type) || "IN_STOCK".equalsIgnoreCase(type) || "Available".equalsIgnoreCase(type)) {
            return Boolean.TRUE;
        }
        if ("OutOfStock".equalsIgnoreCase(type) || "OUT_OF_STOCK".equalsIgnoreCase(type)) {
            return Boolean.FALSE;
        }
        return null;
    }

    private static BigDecimal parseDecimal(JsonNode... nodes) {
        for (JsonNode n : nodes) {
            if (n != null && !n.isMissingNode() && !n.isNull()) {
                if (n.isNumber()) {
                    return n.decimalValue();
                }
                if (n.isTextual() && hasText(n.asText())) {
                    try {
                        return new BigDecimal(n.asText().trim());
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
        }
        return null;
    }

    private static String textOrNull(JsonNode node, String... fieldNames) {
        for (String name : fieldNames) {
            JsonNode child = node.path(name);
            if (child.isTextual() && hasText(child.asText())) {
                return child.asText().trim();
            }
        }
        return null;
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (hasText(v)) return v.trim();
        }
        return null;
    }

    private static boolean hasText(String s) {
        return s != null && !s.isBlank();
    }
}
