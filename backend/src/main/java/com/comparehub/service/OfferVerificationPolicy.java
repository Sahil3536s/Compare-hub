package com.comparehub.service;

import com.comparehub.model.MerchantOffer;

import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Central policy for validating retailer offer provenance, product URL integrity,
 * merchant identity, and freshness.
 */
public final class OfferVerificationPolicy {

    public static final long FRESHNESS_HOURS = 48L;

    private static final Set<String> DISALLOWED_MERCHANTS = Set.of(
            "opencommerce", "opencommerce live", "demo catalog", "dummyjson", "demo", "mock"
    );

    private static final Set<String> DISALLOWED_HOSTS = Set.of(
            "dummyjson.com", "example.com", "www.example.com", "localhost", "127.0.0.1"
    );

    private OfferVerificationPolicy() {
    }

    public static boolean isVerifiedLiveOffer(MerchantOffer offer) {
        return "VERIFIED_LIVE".equals(classifyOffer(offer));
    }

    public static String classifyOffer(MerchantOffer offer) {
        if (offer == null) return "UNVERIFIED";

        // Demo entries are always classified as DEMO and never shown as live prices.
        if ("DEMO".equalsIgnoreCase(offer.getVerificationStatus())
                || "DEMO_CATALOG".equalsIgnoreCase(offer.getDataSource())) {
            return "DEMO";
        }

        // Basic validation of merchant name and product URL.
        if (!isValidMerchant(offer.getMerchant()) || !isValidProductUrl(offer.getProductUrl())) {
            return "UNVERIFIED";
        }

        // Price must be present and positive.
        if (offer.getPrice() == null || offer.getPrice().compareTo(BigDecimal.ZERO) <= 0) {
            return "UNVERIFIED";
        }

        if (!Boolean.TRUE.equals(offer.getIsVerified())
                || !"VERIFIED_LIVE".equalsIgnoreCase(offer.getVerificationStatus())) {
            return "UNVERIFIED";
        }

        // Freshness check – offers older than the configured window are considered STALE.
        Instant verifiedAt = offer.getLastVerifiedAt() != null ? offer.getLastVerifiedAt() : offer.getLastUpdated();
        if (verifiedAt == null || Duration.between(verifiedAt, Instant.now()).toHours() > FRESHNESS_HOURS) {
            return "STALE";
        }

        return "VERIFIED_LIVE";
    }

    /**
     * Returns true for offers that have verified provenance (either current VERIFIED_LIVE or STALE).
     * Demo and unverified offers are always excluded.
     */
    public static boolean isVerifiedOrStaleOffer(MerchantOffer offer) {
        String status = classifyOffer(offer);
        return "VERIFIED_LIVE".equals(status) || "STALE".equals(status);
    }

    public static boolean isValidMerchant(String merchant) {
        if (merchant == null || merchant.isBlank()) return false;
        String lower = merchant.trim().toLowerCase(Locale.ROOT);
        for (String bad : DISALLOWED_MERCHANTS) {
            if (lower.contains(bad)) return false;
        }
        return true;
    }

    public static boolean isValidProductUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) return false;
        try {
            URI uri = URI.create(rawUrl.trim());
            String scheme = uri.getScheme();
            if (!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme)) {
                return false;
            }
            String host = uri.getHost();
            if (host == null || host.isBlank()) return false;
            String lowerHost = host.toLowerCase(Locale.ROOT);
            for (String badHost : DISALLOWED_HOSTS) {
                if (lowerHost.equals(badHost) || lowerHost.endsWith("." + badHost)) {
                    return false;
                }
            }
            // Reject Google search URLs or bare retailer homepages
            if (lowerHost.contains("google.") && uri.getPath() != null && uri.getPath().contains("/search")) {
                return false;
            }
            String path = uri.getPath();
            if (path == null || path.isBlank() || "/".equals(path.trim())) {
                return false;
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static Map<String, String> buildExternalDiscoveryLinks(String productName) {
        Map<String, String> links = new LinkedHashMap<>();
        if (productName == null || productName.isBlank()) return links;
        String encoded = URLEncoder.encode(productName.trim(), StandardCharsets.UTF_8);
        links.put("Amazon India", "https://www.amazon.in/s?k=" + encoded);
        links.put("Flipkart", "https://www.flipkart.com/search?q=" + encoded);
        links.put("Croma", "https://www.croma.com/searchB?q=" + encoded + "%3Arelevance");
        links.put("Reliance Digital", "https://www.reliancedigital.in/search?q=" + encoded);
        links.put("Vijay Sales", "https://www.vijaysales.com/search/" + encoded);
        return links;
    }
}
