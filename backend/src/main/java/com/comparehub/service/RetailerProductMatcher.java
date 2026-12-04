package com.comparehub.service;

import com.comparehub.dto.NormalizedProductOfferDto;
import com.comparehub.model.LaptopSpec;
import com.comparehub.model.Product;
import com.comparehub.model.SmartphoneSpec;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic matcher between CompareHub catalogue products and external retailer listings.
 * Never matches on brand alone; rejects RAM/storage/variant/suffix mismatches for manual review.
 */
@Component
public class RetailerProductMatcher {

    public static final double MIN_MATCH_CONFIDENCE = 0.70;

    private static final Set<String> VARIANT_SUFFIXES = Set.of(
            "pro", "max", "ultra", "plus", "mini", "lite", "fe", "air", "se", "neo", "fold", "flip"
    );

    private static final Pattern RAM_PATTERN = Pattern.compile("\\b(\\d{1,3})\\s*gb\\s*ram\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern STORAGE_PATTERN = Pattern.compile("\\b(64|128|256|512)\\s*gb\\b|\\b([124])\\s*tb\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern APPLE_SILICON_PATTERN = Pattern.compile("\\b(m[1-5](?:\\s*(?:pro|max|ultra))?)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern INTEL_CORE_PATTERN = Pattern.compile("\\b(i[3579]|core\\s*ultra\\s*[579])\\b", Pattern.CASE_INSENSITIVE);

    public record MatchResult(boolean matched, double confidence, String reason) {
        public static MatchResult accepted(double confidence, String reason) {
            return new MatchResult(true, confidence, reason);
        }

        public static MatchResult rejected(double confidence, String reason) {
            return new MatchResult(false, confidence, reason);
        }
    }

    public MatchResult match(Product product, NormalizedProductOfferDto offer) {
        return match(product, null, null, offer);
    }

    public MatchResult match(
            Product product,
            SmartphoneSpec smartphoneSpec,
            LaptopSpec laptopSpec,
            NormalizedProductOfferDto offer
    ) {
        if (product == null || offer == null) {
            return MatchResult.rejected(0.0, "Missing product or offer");
        }

        String offerTitle = firstNonBlank(offer.getTitle(), offer.getProductName());
        if (offerTitle == null) {
            return MatchResult.rejected(0.0, "Offer title missing");
        }

        String normalizedOfferTitle = normalize(offerTitle);
        String productBrand = product.getBrand() != null && !product.getBrand().isBlank()
                ? product.getBrand().trim()
                : null;
        String offerBrand = offer.getBrand();

        // 1. Brand check
        if (productBrand != null) {
            String normProdBrand = normalize(productBrand);
            if (offerBrand != null && !normalize(offerBrand).contains(normProdBrand) && !normProdBrand.contains(normalize(offerBrand))) {
                return MatchResult.rejected(0.0, "Brand mismatch: expected " + productBrand + ", got " + offerBrand);
            }
            if (!normalizedOfferTitle.contains(normProdBrand)) {
                return MatchResult.rejected(0.0, "Brand not present in retailer title: " + productBrand);
            }
        }

        // 2. Model check (never match on brand alone)
        String productModel = firstNonBlank(
                smartphoneSpec != null ? smartphoneSpec.getModel() : null,
                laptopSpec != null ? laptopSpec.getModel() : null,
                product.getName()
        );
        if (productModel == null) {
            return MatchResult.rejected(0.0, "Catalogue model missing");
        }

        Set<String> modelTokens = tokenizeWithoutBrand(productModel, productBrand);
        if (modelTokens.isEmpty()) {
            return MatchResult.rejected(0.0, "Insufficient model tokens (brand-only match forbidden)");
        }

        Set<String> offerTokens = tokenize(offerTitle);
        long matchedModelTokens = modelTokens.stream().filter(offerTokens::contains).count();
        double modelRecall = (double) matchedModelTokens / modelTokens.size();
        if (modelRecall < 0.75) {
            return MatchResult.rejected(modelRecall * 0.5, "Model mismatch: insufficient token overlap (" + matchedModelTokens + "/" + modelTokens.size() + ")");
        }

        // 3. Variant suffix safety check (e.g., iPhone 15 vs iPhone 15 Pro / Pro Max)
        for (String suffix : VARIANT_SUFFIXES) {
            boolean prodHas = modelTokens.contains(suffix) || tokenize(product.getName()).contains(suffix);
            boolean offerHas = offerTokens.contains(suffix);
            if (prodHas != offerHas) {
                return MatchResult.rejected(0.35, "Model variant suffix mismatch on '" + suffix + "'");
            }
        }

        // 4. Model number check if both provide one
        String prodModelNum = firstNonBlank(
                smartphoneSpec != null ? smartphoneSpec.getModelNumber() : null,
                laptopSpec != null ? laptopSpec.getModelNumber() : null
        );
        if (prodModelNum != null && offer.getModelNumber() != null
                && !normalize(prodModelNum).equals(normalize(offer.getModelNumber()))) {
            return MatchResult.rejected(0.25, "Model number mismatch");
        }

        // 5. RAM check
        String prodRam = normalizeCapacity(firstNonBlank(
                smartphoneSpec != null ? smartphoneSpec.getRam() : null,
                laptopSpec != null && laptopSpec.getRamGb() != null ? laptopSpec.getRamGb() + "GB" : null,
                extractRam(product.getName())
        ));
        String offerRam = normalizeCapacity(firstNonBlank(offer.getRam(), extractRam(offerTitle)));
        if (prodRam != null && offerRam != null && !prodRam.equals(offerRam)) {
            return MatchResult.rejected(0.40, "RAM variant mismatch: expected " + prodRam + ", got " + offerRam);
        }

        // 6. Storage check
        String prodStorage = normalizeCapacity(firstNonBlank(
                smartphoneSpec != null ? smartphoneSpec.getStorage() : null,
                laptopSpec != null && laptopSpec.getStorageGb() != null ? laptopSpec.getStorageGb() + "GB" : null,
                extractStorage(product.getName())
        ));
        String offerStorage = normalizeCapacity(firstNonBlank(offer.getStorage(), extractStorage(offerTitle)));
        if (prodStorage != null && offerStorage != null && !prodStorage.equals(offerStorage)) {
            return MatchResult.rejected(0.40, "Storage variant mismatch: expected " + prodStorage + ", got " + offerStorage);
        }

        // 7. Laptop processor/generation check
        if (laptopSpec != null && laptopSpec.getProcessorModel() != null) {
            String prodCpu = extractProcessorFamily(laptopSpec.getProcessorModel());
            String offerCpu = extractProcessorFamily(offerTitle);
            if (prodCpu != null && offerCpu != null && !prodCpu.equals(offerCpu)) {
                return MatchResult.rejected(0.40, "Processor mismatch: expected " + prodCpu + ", got " + offerCpu);
            }
        }

        double confidence = 0.70 + (0.20 * modelRecall);
        if (prodRam != null && prodRam.equals(offerRam)) confidence += 0.05;
        if (prodStorage != null && prodStorage.equals(offerStorage)) confidence += 0.05;
        confidence = Math.min(1.0, confidence);

        if (confidence < MIN_MATCH_CONFIDENCE) {
            return MatchResult.rejected(confidence, "Confidence below threshold for automatic match");
        }
        return MatchResult.accepted(confidence, "Matched brand, model, and available variant attributes");
    }

    private static Set<String> tokenizeWithoutBrand(String text, String brand) {
        Set<String> tokens = tokenize(text);
        if (brand != null) {
            tokens.removeAll(tokenize(brand));
        }
        // Remove capacity tokens so model matching focuses on model identity
        tokens.removeIf(t -> t.matches("\\d+(gb|tb|mah|mp|hz|w)"));
        return tokens;
    }

    private static Set<String> tokenize(String text) {
        if (text == null || text.isBlank()) return new LinkedHashSet<>();
        String clean = text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
        if (clean.isEmpty()) return new LinkedHashSet<>();
        return new LinkedHashSet<>(Arrays.asList(clean.split("\\s+")));
    }

    private static String normalize(String text) {
        if (text == null) return "";
        return text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
    }

    private static String normalizeCapacity(String cap) {
        if (cap == null || cap.isBlank()) return null;
        String norm = cap.toLowerCase(Locale.ROOT).replaceAll("\\s+", "").replace("ram", "");
        if ("1024gb".equals(norm)) return "1tb";
        if ("2048gb".equals(norm)) return "2tb";
        return norm;
    }

    private static String extractRam(String text) {
        if (text == null) return null;
        Matcher m = RAM_PATTERN.matcher(text);
        return m.find() ? m.group(1) + "gb" : null;
    }

    private static String extractStorage(String text) {
        if (text == null) return null;
        Matcher m = STORAGE_PATTERN.matcher(text);
        if (!m.find()) return null;
        if (m.group(1) != null) return m.group(1) + "gb";
        if (m.group(2) != null) return m.group(2) + "tb";
        return null;
    }

    private static String extractProcessorFamily(String text) {
        if (text == null) return null;
        Matcher apple = APPLE_SILICON_PATTERN.matcher(text);
        if (apple.find()) return normalize(apple.group(1));
        Matcher intel = INTEL_CORE_PATTERN.matcher(text);
        if (intel.find()) return normalize(intel.group(1));
        return null;
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) return v.trim();
        }
        return null;
    }
}
