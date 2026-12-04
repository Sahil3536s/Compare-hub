package com.comparehub.service.impl;

import com.comparehub.dto.*;
import com.comparehub.exception.ResourceNotFoundException;
import com.comparehub.model.MerchantOffer;
import com.comparehub.model.Product;
import com.comparehub.model.SmartphoneSpec;
import com.comparehub.provider.SmartphoneCatalogueSource;
import com.comparehub.repository.ProductRepository;
import com.comparehub.repository.SmartphoneSpecRepository;
import com.comparehub.service.OfferVerificationPolicy;
import com.comparehub.service.ProductAttributeExtractor;
import com.comparehub.service.SmartphoneCatalogueService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class SmartphoneCatalogueServiceImpl implements SmartphoneCatalogueService {

    public static final String CATEGORY_SMARTPHONES = "Smartphones";
    private static final String NOT_AVAILABLE = "Not available";

    private static final Pattern NUMBER_PATTERN = Pattern.compile("(\\d+(?:\\.\\d+)?)");
    private static final Pattern COMPACT_UNIT_PATTERN = Pattern.compile("(\\d+)\\s+(gb|tb|hz|mah|w)\\b", Pattern.CASE_INSENSITIVE);

    private static final Map<String, String> BRAND_ALIASES = Map.ofEntries(
            Map.entry("iphone", "apple"),
            Map.entry("galaxy", "samsung"),
            Map.entry("pixel", "google"),
            Map.entry("moto", "motorola"),
            Map.entry("redmi", "xiaomi"),
            Map.entry("poco", "xiaomi")
    );

    private static final List<String> PRIORITY_BRAND_QUERIES = List.of(
            "iPhone 16", "iPhone 15", "Galaxy S24", "Galaxy S25", "Pixel 9", "Pixel 8",
            "OnePlus 13", "OnePlus 12", "Xiaomi 14", "Redmi Note", "POCO",
            "Realme", "Motorola", "Nothing Phone", "Vivo", "Oppo", "iQOO"
    );

    private static final Set<String> NON_SMARTPHONE_KEYWORDS = Set.of(
            "tablet", "ipad", "smartwatch", "watch", "earbuds", "airpods", "headphones",
            "laptop", "macbook", "charger", "case", "cover", "adapter", "cable",
            "router", "modem", "television", "smart tv", "camera", "speaker", "prototype"
    );

    private enum UpsertOutcome {
        INSERTED, UPDATED, SKIPPED_DUPLICATE, REJECTED
    }

    private record UpsertResult(UpsertOutcome outcome, SmartphoneProductDto product) {}

    private final ProductRepository productRepository;
    private final SmartphoneSpecRepository smartphoneSpecRepository;
    private final ProductAttributeExtractor attributeExtractor;
    private final List<SmartphoneCatalogueSource> catalogueSources;

    @Override
    @Transactional
    public SmartphoneProductDto upsertSmartphone(SmartphoneCatalogueEntryDto entry) {
        UpsertResult result = upsertSmartphoneWithOutcome(entry);
        if (result.outcome() == UpsertOutcome.REJECTED) {
            throw new IllegalArgumentException("Entry rejected: cannot be confidently classified as a smartphone");
        }
        return result.product();
    }

    private UpsertResult upsertSmartphoneWithOutcome(SmartphoneCatalogueEntryDto entry) {
        if (entry == null || !hasText(entry.getName())) {
            return new UpsertResult(UpsertOutcome.REJECTED, null);
        }

        String normalizedBrand = normalizeBrand(entry.getBrand(), entry.getName());
        if (!isValidSmartphoneEntry(entry, normalizedBrand)) {
            return new UpsertResult(UpsertOutcome.REJECTED, null);
        }
        ProductAttributesDto extracted = attributeExtractor != null
                ? attributeExtractor.extractAttributes(entry.getName(), normalizedBrand, CATEGORY_SMARTPHONES)
                : null;

        String ram = firstNonBlank(entry.getRam(), extracted != null ? extracted.getRam() : null);
        if (ram != null && attributeExtractor != null) {
            String rNorm = attributeExtractor.normalizeRam(ram);
            if (rNorm != null) ram = rNorm;
        }
        Integer ramGb = entry.getRamGb() != null ? entry.getRamGb() : parseGb(ram);

        String storage = firstNonBlank(entry.getStorage(), extracted != null ? extracted.getStorage() : null);
        if (storage != null && attributeExtractor != null) {
            String sNorm = attributeExtractor.normalizeStorage(storage);
            if (sNorm != null) storage = sNorm;
        }
        Integer storageGb = entry.getStorageGb() != null ? entry.getStorageGb() : parseStorageGb(storage);

        String variant = firstNonBlank(entry.getVariant(), extracted != null ? extracted.getVariant() : null);
        String model = firstNonBlank(entry.getModel(), extracted != null ? extracted.getModel() : null, entry.getName().trim());
        String modelNumber = firstNonBlank(entry.getModelNumber(), extracted != null ? extracted.getModelNumber() : null);
        String color = firstNonBlank(entry.getColor(), extracted != null ? extracted.getColor() : null);
        String networkType = firstNonBlank(entry.getNetworkType(),
                Boolean.TRUE.equals(entry.getFiveGSupport()) ? "5G" : null,
                extracted != null ? extracted.getNetwork() : null);
        Boolean fiveG = entry.getFiveGSupport() != null
                ? entry.getFiveGSupport()
                : ("5G".equalsIgnoreCase(networkType) ? Boolean.TRUE : null);

        String canonicalKey = buildStrictCanonicalKey(normalizedBrand, model, variant, ram, storage, modelNumber, color);

        // Idempotent duplicate detection
        Optional<SmartphoneSpec> existingSpec = Optional.empty();
        if (hasText(entry.getProductSource()) && hasText(entry.getSourceProductId())) {
            existingSpec = smartphoneSpecRepository.findByProductSourceAndSourceProductId(
                    entry.getProductSource().trim(), entry.getSourceProductId().trim());
        }
        if (existingSpec.isEmpty() && canonicalKey != null) {
            existingSpec = smartphoneSpecRepository.findByCanonicalKey(canonicalKey);
        }

        Product product;
        SmartphoneSpec spec;
        boolean isNew = false;
        boolean updated = false;
        if (existingSpec.isPresent()) {
            spec = existingSpec.get();
            product = spec.getProduct();
        } else {
            Optional<Product> existingByName = productRepository.findFirstByNameIgnoreCase(entry.getName().trim());
            if (existingByName.isPresent() && CATEGORY_SMARTPHONES.equalsIgnoreCase(existingByName.get().getCategory())) {
                Product matchedProduct = existingByName.get();
                product = matchedProduct;
                spec = smartphoneSpecRepository.findByProductId(matchedProduct.getId())
                        .orElseGet(() -> SmartphoneSpec.builder().product(matchedProduct).build());
                if (spec.getId() == null) updated = true;
            } else {
                isNew = true;
                product = Product.builder()
                        .name(entry.getName().trim())
                        .brand(normalizedBrand)
                        .category(CATEGORY_SMARTPHONES)
                        .imageUrl(entry.getImageUrl())
                        .offers(new ArrayList<>())
                        .build();
                product = productRepository.save(product);
                spec = SmartphoneSpec.builder().product(product).build();
            }
        }

        // Fill missing Product fields without erasing existing verified data
        if (!hasText(product.getBrand()) && hasText(normalizedBrand)) {
            product.setBrand(normalizedBrand);
            updated = true;
        }
        if (!hasText(product.getImageUrl()) && hasText(entry.getImageUrl())) {
            product.setImageUrl(entry.getImageUrl().trim());
            updated = true;
        }
        if (isNew || updated) {
            product = productRepository.save(product);
        }

        // Merge SmartphoneSpec fields non-destructively
        if (!hasText(spec.getCanonicalKey()) && hasText(canonicalKey)) { spec.setCanonicalKey(canonicalKey); updated = true; }
        if (!hasText(spec.getModel()) && hasText(model)) { spec.setModel(model); updated = true; }
        if (!hasText(spec.getModelNumber()) && hasText(modelNumber)) { spec.setModelNumber(modelNumber); updated = true; }
        if (!hasText(spec.getVariant()) && hasText(variant)) { spec.setVariant(variant); updated = true; }
        if (!hasText(spec.getRam()) && hasText(ram)) { spec.setRam(ram); updated = true; }
        if (spec.getRamGb() == null && ramGb != null) { spec.setRamGb(ramGb); updated = true; }
        if (!hasText(spec.getStorage()) && hasText(storage)) { spec.setStorage(storage); updated = true; }
        if (spec.getStorageGb() == null && storageGb != null) { spec.setStorageGb(storageGb); updated = true; }
        if (!hasText(spec.getColor()) && hasText(color)) { spec.setColor(color); updated = true; }
        if (!hasText(spec.getNetworkType()) && hasText(networkType)) { spec.setNetworkType(networkType); updated = true; }
        if (!hasText(spec.getSku()) && hasText(entry.getSku())) { spec.setSku(entry.getSku()); updated = true; }

        if (spec.getDisplaySizeInches() == null && entry.getDisplaySizeInches() != null) { spec.setDisplaySizeInches(entry.getDisplaySizeInches()); updated = true; }
        if (!hasText(spec.getDisplayResolution()) && hasText(entry.getDisplayResolution())) { spec.setDisplayResolution(entry.getDisplayResolution()); updated = true; }
        if (!hasText(spec.getDisplayTechnology()) && hasText(entry.getDisplayTechnology())) { spec.setDisplayTechnology(entry.getDisplayTechnology()); updated = true; }
        if (spec.getRefreshRateHz() == null && entry.getRefreshRateHz() != null) { spec.setRefreshRateHz(entry.getRefreshRateHz()); updated = true; }
        if (spec.getPeakBrightnessNits() == null && entry.getPeakBrightnessNits() != null) { spec.setPeakBrightnessNits(entry.getPeakBrightnessNits()); updated = true; }

        if (!hasText(spec.getProcessor()) && hasText(entry.getProcessor())) { spec.setProcessor(entry.getProcessor()); updated = true; }
        if (!hasText(spec.getChipset()) && hasText(entry.getChipset())) { spec.setChipset(entry.getChipset()); updated = true; }
        if (!hasText(spec.getCpuDetails()) && hasText(entry.getCpuDetails())) { spec.setCpuDetails(entry.getCpuDetails()); updated = true; }
        if (!hasText(spec.getGpu()) && hasText(entry.getGpu())) { spec.setGpu(entry.getGpu()); updated = true; }

        if (!hasText(spec.getRearCamera()) && hasText(entry.getRearCamera())) { spec.setRearCamera(entry.getRearCamera()); updated = true; }
        if (!hasText(spec.getFrontCamera()) && hasText(entry.getFrontCamera())) { spec.setFrontCamera(entry.getFrontCamera()); updated = true; }
        if (!hasText(spec.getVideoRecording()) && hasText(entry.getVideoRecording())) { spec.setVideoRecording(entry.getVideoRecording()); updated = true; }

        if (spec.getBatteryCapacityMah() == null && entry.getBatteryCapacityMah() != null) { spec.setBatteryCapacityMah(entry.getBatteryCapacityMah()); updated = true; }
        if (spec.getWiredChargingW() == null && entry.getWiredChargingW() != null) { spec.setWiredChargingW(entry.getWiredChargingW()); updated = true; }
        if (spec.getWirelessCharging() == null && entry.getWirelessCharging() != null) { spec.setWirelessCharging(entry.getWirelessCharging()); updated = true; }
        if (spec.getWirelessChargingW() == null && entry.getWirelessChargingW() != null) { spec.setWirelessChargingW(entry.getWirelessChargingW()); updated = true; }

        if (!hasText(spec.getOperatingSystem()) && hasText(entry.getOperatingSystem())) { spec.setOperatingSystem(entry.getOperatingSystem()); updated = true; }
        if (spec.getFiveGSupport() == null && fiveG != null) { spec.setFiveGSupport(fiveG); updated = true; }
        if (!hasText(spec.getWifiSpec()) && hasText(entry.getWifiSpec())) { spec.setWifiSpec(entry.getWifiSpec()); updated = true; }
        if (!hasText(spec.getBluetoothSpec()) && hasText(entry.getBluetoothSpec())) { spec.setBluetoothSpec(entry.getBluetoothSpec()); updated = true; }
        if (spec.getNfc() == null && entry.getNfc() != null) { spec.setNfc(entry.getNfc()); updated = true; }
        if (!hasText(spec.getUsbType()) && hasText(entry.getUsbType())) { spec.setUsbType(entry.getUsbType()); updated = true; }

        Integer resolvedLaunchYear = entry.getLaunchYear() != null ? entry.getLaunchYear()
                : (entry.getLaunchDate() != null ? Integer.valueOf(entry.getLaunchDate().getYear()) : null);
        if (spec.getLaunchYear() == null && resolvedLaunchYear != null) { spec.setLaunchYear(resolvedLaunchYear); updated = true; }
        if (spec.getLaunchDate() == null && entry.getLaunchDate() != null) { spec.setLaunchDate(entry.getLaunchDate()); updated = true; }
        if (!hasText(spec.getDimensions()) && hasText(entry.getDimensions())) { spec.setDimensions(entry.getDimensions()); updated = true; }
        if (spec.getWeightGrams() == null && entry.getWeightGrams() != null) { spec.setWeightGrams(entry.getWeightGrams()); updated = true; }
        if (!hasText(spec.getWaterResistance()) && hasText(entry.getWaterResistance())) { spec.setWaterResistance(entry.getWaterResistance()); updated = true; }

        if (!hasText(spec.getProductSource()) && hasText(entry.getProductSource())) { spec.setProductSource(entry.getProductSource()); updated = true; }
        if (!hasText(spec.getSourceProductId()) && hasText(entry.getSourceProductId())) { spec.setSourceProductId(entry.getSourceProductId()); updated = true; }
        if (hasText(entry.getVerificationStatus()) && "UNVERIFIED".equals(spec.getVerificationStatus())) {
            spec.setVerificationStatus(entry.getVerificationStatus());
            updated = true;
        }

        if (isNew || updated) {
            spec = smartphoneSpecRepository.save(spec);
            product.setSmartphoneSpec(spec);
        }

        UpsertOutcome outcome = isNew ? UpsertOutcome.INSERTED
                : (updated ? UpsertOutcome.UPDATED : UpsertOutcome.SKIPPED_DUPLICATE);
        return new UpsertResult(outcome, toProductDto(product));
    }

    private boolean isValidSmartphoneEntry(SmartphoneCatalogueEntryDto entry, String normalizedBrand) {
        String name = entry.getName().trim();
        if (name.matches("^Q\\d+$") || name.length() < 3) {
            return false;
        }
        String lower = name.toLowerCase(Locale.ROOT);
        for (String banned : NON_SMARTPHONE_KEYWORDS) {
            if (lower.matches(".*\\b" + Pattern.quote(banned) + "\\b.*")) {
                return false;
            }
        }
        // Require either a known/resolved brand or smartphone model/spec indicator
        boolean hasBrand = hasText(normalizedBrand) && !"Generic".equalsIgnoreCase(normalizedBrand);
        boolean hasPhoneSignal = lower.contains("phone") || lower.contains("galaxy") || lower.contains("pixel")
                || lower.contains("redmi") || lower.contains("iphone") || lower.contains("oneplus")
                || lower.contains("xperia") || lower.contains("moto") || lower.contains("iqoo");
        return hasBrand || hasPhoneSignal;
    }

    @Override
    @Transactional
    public Map<String, Object> importCatalogue(List<SmartphoneCatalogueEntryDto> entries) {
        int fetchedCount = entries != null ? entries.size() : 0;
        int insertedCount = 0;
        int updatedCount = 0;
        int skippedDuplicateCount = 0;
        int rejectedCount = 0;
        int failedCount = 0;
        List<Long> ids = new ArrayList<>();

        if (entries != null) {
            for (SmartphoneCatalogueEntryDto entry : entries) {
                try {
                    UpsertResult res = upsertSmartphoneWithOutcome(entry);
                    switch (res.outcome()) {
                        case INSERTED -> { insertedCount++; if (res.product() != null) ids.add(res.product().getId()); }
                        case UPDATED -> { updatedCount++; if (res.product() != null) ids.add(res.product().getId()); }
                        case SKIPPED_DUPLICATE -> { skippedDuplicateCount++; if (res.product() != null) ids.add(res.product().getId()); }
                        case REJECTED -> rejectedCount++;
                    }
                } catch (Exception e) {
                    failedCount++;
                    log.warn("Failed importing smartphone entry '{}': {}", entry != null ? entry.getName() : "null", e.getMessage());
                }
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("fetchedCount", fetchedCount);
        result.put("insertedCount", insertedCount);
        result.put("updatedCount", updatedCount);
        result.put("skippedDuplicateCount", skippedDuplicateCount);
        result.put("rejectedCount", rejectedCount);
        result.put("failedCount", failedCount);
        result.put("processed", insertedCount + updatedCount);
        result.put("skipped", skippedDuplicateCount + rejectedCount);
        result.put("productIds", ids);
        return result;
    }

    @Override
    @Transactional
    public Map<String, Object> syncFromExternalSources(String query, int limit) {
        int fetchedCount = 0;
        int insertedCount = 0;
        int updatedCount = 0;
        int skippedDuplicateCount = 0;
        int rejectedCount = 0;
        int failedCount = 0;
        List<String> sourcesUsed = new ArrayList<>();
        List<String> sourcesSkipped = new ArrayList<>();

        List<String> queriesToRun = hasText(query)
                ? List.of(query.trim())
                : PRIORITY_BRAND_QUERIES;
        int perQueryLimit = hasText(query)
                ? Math.max(1, Math.min(limit, 50))
                : Math.max(2, Math.min(5, limit / 4 + 1));

        if (catalogueSources != null) {
            for (SmartphoneCatalogueSource source : catalogueSources) {
                if (!source.isConfigured()) {
                    sourcesSkipped.add(source.getSourceName());
                    continue;
                }
                sourcesUsed.add(source.getSourceName());
                for (int i = 0; i < queriesToRun.size(); i++) {
                    String q = queriesToRun.get(i);
                    List<SmartphoneCatalogueEntryDto> fetched = source.fetchSmartphones(q, perQueryLimit, 0);
                    fetchedCount += fetched.size();
                    for (SmartphoneCatalogueEntryDto entry : fetched) {
                        try {
                            UpsertResult res = upsertSmartphoneWithOutcome(entry);
                            switch (res.outcome()) {
                                case INSERTED -> insertedCount++;
                                case UPDATED -> updatedCount++;
                                case SKIPPED_DUPLICATE -> skippedDuplicateCount++;
                                case REJECTED -> rejectedCount++;
                            }
                        } catch (Exception e) {
                            failedCount++;
                            log.warn("Failed syncing smartphone entry '{}': {}", entry != null ? entry.getName() : "null", e.getMessage());
                        }
                    }
                    if (queriesToRun.size() > 1 && i < queriesToRun.size() - 1) {
                        try { Thread.sleep(150); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
                    }
                }
            }
        }

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("query", query);
        summary.put("fetchedCount", fetchedCount);
        summary.put("insertedCount", insertedCount);
        summary.put("updatedCount", updatedCount);
        summary.put("skippedDuplicateCount", skippedDuplicateCount);
        summary.put("rejectedCount", rejectedCount);
        summary.put("failedCount", failedCount);
        summary.put("fetched", fetchedCount);
        summary.put("imported", insertedCount + updatedCount);
        summary.put("sourcesUsed", sourcesUsed);
        summary.put("sourcesSkipped", sourcesSkipped);
        return summary;
    }

    @Override
    public List<Map<String, Object>> getCatalogueSourceStatuses() {
        if (catalogueSources == null) return List.of();
        return catalogueSources.stream()
                .map(SmartphoneCatalogueSource::getStatusMetadata)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public SmartphoneSearchResponseDto searchSmartphones(
            String query,
            String brand,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            String ram,
            String storage,
            String network,
            String displayType,
            BigDecimal minDisplaySize,
            Integer minRefreshRate,
            Integer minBattery,
            Integer minChargingSpeed,
            String os,
            String color,
            Integer launchYear,
            String processor,
            String rearCamera,
            String frontCamera,
            Boolean inStockOnly,
            String sortBy,
            int page,
            int pageSize) {

        int safePage = Math.max(1, page);
        int safePageSize = Math.max(1, Math.min(pageSize, 100));
        String safeSort = hasText(sortBy) ? sortBy.trim().toLowerCase(Locale.ROOT) : "relevance";

        List<Product> allSmartphones = productRepository.findAllSmartphonesWithSpecsAndOffers();
        List<SmartphoneProductDto> allDtos = allSmartphones.stream()
                .map(this::toProductDto)
                .collect(Collectors.toList());

        // Facets are computed from actual catalogue data (never invented)
        SmartphoneFacetsDto facets = buildFacets(allDtos);

        // Apply keyword search & score
        String cleanQuery = query != null ? query.trim() : "";
        List<SmartphoneProductDto> matched = allDtos.stream()
                .filter(dto -> matchesQuery(dto, cleanQuery))
                .filter(dto -> matchesFilters(dto, brand, minPrice, maxPrice, ram, storage, network,
                        displayType, minDisplaySize, minRefreshRate, minBattery, minChargingSpeed,
                        os, color, launchYear, processor, rearCamera, frontCamera, inStockOnly))
                .collect(Collectors.toList());

        sortSmartphones(matched, safeSort, cleanQuery);

        long totalItems = matched.size();
        int totalPages = totalItems == 0 ? 1 : (int) Math.ceil((double) totalItems / safePageSize);
        int fromIndex = Math.min((safePage - 1) * safePageSize, matched.size());
        int toIndex = Math.min(fromIndex + safePageSize, matched.size());
        List<SmartphoneProductDto> paged = matched.subList(fromIndex, toIndex);

        String statusMessage = paged.isEmpty()
                ? (allDtos.isEmpty()
                    ? "Smartphone catalogue is currently empty. Sync from an authorized catalogue source or import smartphone records."
                    : "No smartphones matched the selected search or filter criteria.")
                : "Showing " + paged.size() + " of " + totalItems + " smartphones";

        return SmartphoneSearchResponseDto.builder()
                .query(cleanQuery)
                .sortBy(safeSort)
                .page(safePage)
                .pageSize(safePageSize)
                .totalItems(totalItems)
                .totalPages(totalPages)
                .hasMore(safePage < totalPages)
                .items(paged)
                .facets(facets)
                .catalogueSources(getCatalogueSourceStatuses())
                .statusMessage(statusMessage)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public SmartphoneComparisonDto compareSmartphones(List<Long> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            throw new IllegalArgumentException("At least one smartphone ID is required for comparison");
        }
        List<Long> uniqueIds = productIds.stream().distinct().limit(4).collect(Collectors.toList());
        List<Product> products = productRepository.findAllByIdInWithSpecsAndOffers(uniqueIds);
        if (products.isEmpty()) {
            throw new ResourceNotFoundException("No smartphones found for the provided IDs");
        }

        Map<Long, SmartphoneProductDto> byId = products.stream()
                .map(this::toProductDto)
                .collect(Collectors.toMap(SmartphoneProductDto::getId, Function.identity(), (a, b) -> a));

        List<SmartphoneProductDto> ordered = uniqueIds.stream()
                .map(byId::get)
                .filter(Objects::nonNull)
                .collect(Collectors.toList());

        List<SmartphoneComparisonDto.ComparisonRow> rows = new ArrayList<>();
        addRow(rows, "Identity", "Brand", "brand", ordered, SmartphoneProductDto::getBrand);
        addRow(rows, "Identity", "Model", "model", ordered, p -> p.getSpecs() != null ? p.getSpecs().getModel() : null);
        addRow(rows, "Identity", "Variant", "variant", ordered, p -> p.getSpecs() != null ? p.getSpecs().getVariant() : null);
        addRow(rows, "Identity", "Colour", "color", ordered, p -> p.getSpecs() != null ? p.getSpecs().getColor() : null);
        addRow(rows, "Pricing", "Lowest Verified Price", "price", ordered,
                p -> p.getLowestVerifiedPrice() != null ? "₹" + p.getLowestVerifiedPrice().stripTrailingZeros().toPlainString() : null);
        addRow(rows, "Pricing", "Verified Offers", "offerCount", ordered,
                p -> p.getVerifiedOfferCount() > 0 ? p.getVerifiedOfferCount() + " offer(s)" : "No verified offers available");

        addRow(rows, "Memory & Storage", "RAM", "ram", ordered, p -> p.getSpecs() != null ? p.getSpecs().getRam() : null);
        addRow(rows, "Memory & Storage", "Internal Storage", "storage", ordered, p -> p.getSpecs() != null ? p.getSpecs().getStorage() : null);

        addRow(rows, "Display", "Display Size", "displaySize", ordered,
                p -> p.getSpecs() != null && p.getSpecs().getDisplaySizeInches() != null ? p.getSpecs().getDisplaySizeInches() + "\"" : null);
        addRow(rows, "Display", "Display Technology", "displayTech", ordered, p -> p.getSpecs() != null ? p.getSpecs().getDisplayTechnology() : null);
        addRow(rows, "Display", "Resolution", "resolution", ordered, p -> p.getSpecs() != null ? p.getSpecs().getDisplayResolution() : null);
        addRow(rows, "Display", "Refresh Rate", "refreshRate", ordered,
                p -> p.getSpecs() != null && p.getSpecs().getRefreshRateHz() != null ? p.getSpecs().getRefreshRateHz() + " Hz" : null);

        addRow(rows, "Performance", "Processor", "processor", ordered, p -> p.getSpecs() != null ? p.getSpecs().getProcessor() : null);
        addRow(rows, "Performance", "Chipset", "chipset", ordered, p -> p.getSpecs() != null ? p.getSpecs().getChipset() : null);
        addRow(rows, "Performance", "GPU", "gpu", ordered, p -> p.getSpecs() != null ? p.getSpecs().getGpu() : null);

        addRow(rows, "Camera", "Rear Camera", "rearCamera", ordered, p -> p.getSpecs() != null ? p.getSpecs().getRearCamera() : null);
        addRow(rows, "Camera", "Front Camera", "frontCamera", ordered, p -> p.getSpecs() != null ? p.getSpecs().getFrontCamera() : null);

        addRow(rows, "Battery & Charging", "Battery Capacity", "battery", ordered,
                p -> p.getSpecs() != null && p.getSpecs().getBatteryCapacityMah() != null ? p.getSpecs().getBatteryCapacityMah() + " mAh" : null);
        addRow(rows, "Battery & Charging", "Wired Charging", "wiredCharging", ordered,
                p -> p.getSpecs() != null && p.getSpecs().getWiredChargingW() != null ? p.getSpecs().getWiredChargingW() + "W" : null);
        addRow(rows, "Battery & Charging", "Wireless Charging", "wirelessCharging", ordered,
                p -> p.getSpecs() != null && p.getSpecs().getWirelessCharging() != null
                        ? (p.getSpecs().getWirelessCharging() ? "Yes" : "No") : null);

        addRow(rows, "Software & Connectivity", "Operating System", "os", ordered, p -> p.getSpecs() != null ? p.getSpecs().getOperatingSystem() : null);
        addRow(rows, "Software & Connectivity", "5G / Network", "network", ordered, p -> p.getSpecs() != null ? p.getSpecs().getNetworkType() : null);
        addRow(rows, "Software & Connectivity", "USB Type", "usbType", ordered, p -> p.getSpecs() != null ? p.getSpecs().getUsbType() : null);

        addRow(rows, "Physical", "Dimensions", "dimensions", ordered, p -> p.getSpecs() != null ? p.getSpecs().getDimensions() : null);
        addRow(rows, "Physical", "Weight", "weight", ordered,
                p -> p.getSpecs() != null && p.getSpecs().getWeightGrams() != null ? p.getSpecs().getWeightGrams() + " g" : null);
        addRow(rows, "Physical", "Water Resistance", "waterResistance", ordered, p -> p.getSpecs() != null ? p.getSpecs().getWaterResistance() : null);
        addRow(rows, "Physical", "Launch Year", "launchYear", ordered,
                p -> p.getSpecs() != null && p.getSpecs().getLaunchYear() != null ? String.valueOf(p.getSpecs().getLaunchYear()) : null);

        boolean anyDiff = rows.stream().anyMatch(SmartphoneComparisonDto.ComparisonRow::isDiffers);

        return SmartphoneComparisonDto.builder()
                .smartphones(ordered)
                .rows(rows)
                .hasDifferences(anyDiff)
                .summary("Comparing " + ordered.size() + " smartphone(s). Missing specifications are marked as 'Not available'.")
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public List<SmartphoneProductDto> recommendSmartphones(
            BigDecimal maxBudget,
            String brand,
            Integer minRamGb,
            Integer minStorageGb,
            BigDecimal minDisplaySize,
            Integer minBatteryMah,
            Boolean prioritizeCamera,
            Boolean prioritizePerformance,
            Boolean require5G,
            int limit) {

        int safeLimit = Math.max(1, Math.min(limit, 20));
        List<SmartphoneProductDto> candidates = productRepository.findAllSmartphonesWithSpecsAndOffers()
                .stream()
                .map(this::toProductDto)
                .collect(Collectors.toList());

        List<SmartphoneProductDto> scored = new ArrayList<>();
        for (SmartphoneProductDto dto : candidates) {
            SmartphoneSpecDto s = dto.getSpecs();
            if (hasText(brand) && !"all".equalsIgnoreCase(brand)
                    && (dto.getBrand() == null || !dto.getBrand().equalsIgnoreCase(brand.trim()))) {
                continue;
            }
            if (maxBudget != null) {
                // Only include priced items within budget when budget constraint is specified
                if (dto.getLowestVerifiedPrice() == null || dto.getLowestVerifiedPrice().compareTo(maxBudget) > 0) {
                    continue;
                }
            }
            if (Boolean.TRUE.equals(require5G) && (s == null || !Boolean.TRUE.equals(s.getFiveGSupport()))) {
                continue;
            }
            if (minRamGb != null && (s == null || s.getRamGb() == null || s.getRamGb() < minRamGb)) {
                continue;
            }
            if (minStorageGb != null && (s == null || s.getStorageGb() == null || s.getStorageGb() < minStorageGb)) {
                continue;
            }
            if (minDisplaySize != null && (s == null || s.getDisplaySizeInches() == null || s.getDisplaySizeInches().compareTo(minDisplaySize) < 0)) {
                continue;
            }
            if (minBatteryMah != null && (s == null || s.getBatteryCapacityMah() == null || s.getBatteryCapacityMah() < minBatteryMah)) {
                continue;
            }

            // Score strictly on verified/present data (missing data NEVER earns positive points)
            double score = 0.0;
            List<String> reasons = new ArrayList<>();

            if (dto.getLowestVerifiedPrice() != null) {
                score += 25.0;
                if (maxBudget != null) {
                    reasons.add("Verified lowest price ₹" + dto.getLowestVerifiedPrice().stripTrailingZeros().toPlainString()
                            + " is within your ₹" + maxBudget.stripTrailingZeros().toPlainString() + " budget");
                } else {
                    reasons.add("Verified retailer offer available from " + dto.getCheapestMerchant());
                }
            } else {
                reasons.add("Catalogue match (no verified retailer offers available yet)");
            }

            if (s != null) {
                if (s.getRamGb() != null) {
                    score += Math.min(20.0, s.getRamGb() * 1.25);
                    if (minRamGb != null) {
                        reasons.add(s.getRam() + " RAM meets your " + minRamGb + "GB+ requirement");
                    }
                }
                if (s.getStorageGb() != null) {
                    score += Math.min(15.0, s.getStorageGb() / 64.0 * 3.0);
                    if (minStorageGb != null) {
                        reasons.add(s.getStorage() + " storage meets your requirement");
                    }
                }
                if (s.getBatteryCapacityMah() != null) {
                    score += Math.min(15.0, (s.getBatteryCapacityMah() / 6000.0) * 15.0);
                    if (minBatteryMah != null || s.getBatteryCapacityMah() >= 5000) {
                        reasons.add(s.getBatteryCapacityMah() + " mAh battery");
                    }
                }
                if (Boolean.TRUE.equals(prioritizeCamera) && hasText(s.getRearCamera())) {
                    score += 15.0;
                    reasons.add("Rear camera: " + s.getRearCamera());
                }
                if (Boolean.TRUE.equals(prioritizePerformance) && hasText(s.getProcessor())) {
                    score += 15.0;
                    reasons.add("Processor: " + s.getProcessor());
                }
                if (Boolean.TRUE.equals(s.getFiveGSupport())) {
                    score += 5.0;
                }
            }

            dto.setRecommendationScore(Math.round(score * 10.0) / 10.0);
            dto.setRecommendationReasons(reasons);
            scored.add(dto);
        }

        scored.sort(Comparator.comparing(SmartphoneProductDto::getRecommendationScore, Comparator.nullsLast(Comparator.reverseOrder())));
        return scored.stream().limit(safeLimit).collect(Collectors.toList());
    }

    @Override
    public SmartphoneSpecDto toSpecDto(SmartphoneSpec spec) {
        if (spec == null) return null;
        return SmartphoneSpecDto.builder()
                .canonicalKey(spec.getCanonicalKey())
                .model(spec.getModel())
                .modelNumber(spec.getModelNumber())
                .variant(spec.getVariant())
                .ram(spec.getRam())
                .ramGb(spec.getRamGb())
                .storage(spec.getStorage())
                .storageGb(spec.getStorageGb())
                .color(spec.getColor())
                .networkType(spec.getNetworkType())
                .sku(spec.getSku())
                .displaySizeInches(spec.getDisplaySizeInches())
                .displayResolution(spec.getDisplayResolution())
                .displayTechnology(spec.getDisplayTechnology())
                .refreshRateHz(spec.getRefreshRateHz())
                .peakBrightnessNits(spec.getPeakBrightnessNits())
                .processor(spec.getProcessor())
                .chipset(spec.getChipset())
                .cpuDetails(spec.getCpuDetails())
                .gpu(spec.getGpu())
                .rearCamera(spec.getRearCamera())
                .frontCamera(spec.getFrontCamera())
                .videoRecording(spec.getVideoRecording())
                .batteryCapacityMah(spec.getBatteryCapacityMah())
                .wiredChargingW(spec.getWiredChargingW())
                .wirelessCharging(spec.getWirelessCharging())
                .wirelessChargingW(spec.getWirelessChargingW())
                .operatingSystem(spec.getOperatingSystem())
                .fiveGSupport(spec.getFiveGSupport())
                .wifiSpec(spec.getWifiSpec())
                .bluetoothSpec(spec.getBluetoothSpec())
                .nfc(spec.getNfc())
                .usbType(spec.getUsbType())
                .launchYear(spec.getLaunchYear())
                .launchDate(spec.getLaunchDate())
                .dimensions(spec.getDimensions())
                .weightGrams(spec.getWeightGrams())
                .waterResistance(spec.getWaterResistance())
                .productSource(spec.getProductSource())
                .sourceProductId(spec.getSourceProductId())
                .verificationStatus(spec.getVerificationStatus())
                .build();
    }

    @Override
    public SmartphoneProductDto toProductDto(Product product) {
        SmartphoneSpecDto specDto = toSpecDto(product.getSmartphoneSpec());
        if (specDto == null && attributeExtractor != null) {
            ProductAttributesDto extracted = attributeExtractor.extractAttributes(
                    product.getName(), product.getBrand(), product.getCategory());
            if (extracted != null) {
                specDto = SmartphoneSpecDto.builder()
                        .canonicalKey(extracted.getCanonicalKey())
                        .model(extracted.getModel())
                        .modelNumber(extracted.getModelNumber())
                        .variant(extracted.getVariant())
                        .ram(extracted.getRam())
                        .ramGb(parseGb(extracted.getRam()))
                        .storage(extracted.getStorage())
                        .storageGb(parseStorageGb(extracted.getStorage()))
                        .color(extracted.getColor())
                        .processor(extracted.getProcessor())
                        .networkType(extracted.getNetwork())
                        .fiveGSupport("5G".equalsIgnoreCase(extracted.getNetwork()) ? Boolean.TRUE : null)
                        .build();
            }
        }

        List<MerchantOffer> rawOffers = product.getOffers() != null ? product.getOffers() : List.of();
        List<MerchantOffer> verifiedOffers = rawOffers.stream()
                .filter(OfferVerificationPolicy::isVerifiedOrStaleOffer)
                .sorted(Comparator.comparing(MerchantOffer::getPrice))
                .collect(Collectors.toList());
        boolean hasLiveOffer = verifiedOffers.stream()
                .anyMatch(OfferVerificationPolicy::isVerifiedLiveOffer);
        List<MerchantOffer> displayOffers = hasLiveOffer
                ? verifiedOffers.stream().filter(OfferVerificationPolicy::isVerifiedLiveOffer).collect(Collectors.toList())
                : verifiedOffers;

        List<NormalizedProductOfferDto> normOffers = displayOffers.stream()
                .map(off -> {
                    String status = OfferVerificationPolicy.classifyOffer(off);
                    java.time.Instant verifiedAt = off.getLastVerifiedAt() != null ? off.getLastVerifiedAt() : off.getLastUpdated();
                    return NormalizedProductOfferDto.builder()
                            .productId(product.getId())
                            .productName(product.getName())
                            .title(product.getName())
                            .merchant(off.getMerchant())
                            .provider(off.getMerchant())
                            .price(off.getPrice())
                            .currentPrice(off.getPrice())
                            .originalPrice(off.getOriginalPrice())
                            .currency("INR")
                            .productUrl(off.getProductUrl())
                            .inStock(off.getInStock())
                            .availability(off.getInStock())
                            .rating(off.getRating() != null ? off.getRating().doubleValue() : null)
                            .delivery(off.getDeliveryText())
                            .deliveryEstimate(off.getDeliveryText())
                            .imageUrl(product.getImageUrl())
                            .brand(product.getBrand())
                            .category(product.getCategory())
                            .dataSource(status)
                            .lastUpdated(verifiedAt)
                            .live("VERIFIED_LIVE".equals(status))
                            .build();
                })
                .collect(Collectors.toList());

        BigDecimal lowest = normOffers.isEmpty() ? null : normOffers.get(0).getPrice();
        BigDecimal highest = normOffers.isEmpty() ? null : normOffers.get(normOffers.size() - 1).getPrice();
        String cheapestMerchant = normOffers.isEmpty() ? null : normOffers.get(0).getMerchant();
        String cheapestProductUrl = normOffers.isEmpty() ? null : normOffers.get(0).getProductUrl();
        java.time.Instant lastVerifiedAt = normOffers.isEmpty() ? null : normOffers.get(0).getLastUpdated();
        String priceFreshnessStatus = normOffers.isEmpty() ? "UNAVAILABLE" : (hasLiveOffer ? "VERIFIED_LIVE" : "STALE");

        return SmartphoneProductDto.builder()
                .id(product.getId())
                .name(product.getName())
                .brand(product.getBrand())
                .category(product.getCategory())
                .imageUrl(product.getImageUrl())
                .specs(specDto)
                .lowestVerifiedPrice(lowest)
                .highestVerifiedPrice(highest)
                .cheapestMerchant(cheapestMerchant)
                .cheapestProductUrl(cheapestProductUrl)
                .priceFreshnessStatus(priceFreshnessStatus)
                .lastVerifiedAt(lastVerifiedAt)
                .verifiedOfferCount(normOffers.size())
                .catalogueOnly(normOffers.isEmpty())
                .offers(normOffers)
                .externalRetailerLinks(OfferVerificationPolicy.buildExternalDiscoveryLinks(product.getName()))
                .build();
    }

    private void addRow(
            List<SmartphoneComparisonDto.ComparisonRow> rows,
            String section,
            String label,
            String key,
            List<SmartphoneProductDto> phones,
            Function<SmartphoneProductDto, String> extractor) {
        Map<Long, String> values = new LinkedHashMap<>();
        Set<String> distinctRealValues = new HashSet<>();
        for (SmartphoneProductDto phone : phones) {
            String val = extractor.apply(phone);
            if (hasText(val)) {
                values.put(phone.getId(), val.trim());
                distinctRealValues.add(val.trim().toLowerCase(Locale.ROOT));
            } else {
                values.put(phone.getId(), NOT_AVAILABLE);
            }
        }
        rows.add(SmartphoneComparisonDto.ComparisonRow.builder()
                .section(section)
                .label(label)
                .key(key)
                .differs(distinctRealValues.size() > 1)
                .values(values)
                .build());
    }

    private boolean matchesQuery(SmartphoneProductDto dto, String query) {
        if (!hasText(query)) return true;

        String normalizedQuery = normalizeSearchText(query);
        String searchable = normalizeSearchText(buildSearchableText(dto));
        if (searchable.contains(normalizedQuery)) {
            return true;
        }

        String[] tokens = normalizedQuery.split("\\s+");
        for (String token : tokens) {
            if (token.isBlank()) continue;
            String mapped = BRAND_ALIASES.getOrDefault(token, token);
            if (!searchable.contains(token) && !searchable.contains(mapped)) {
                return false;
            }
        }
        return true;
    }

    private String buildSearchableText(SmartphoneProductDto dto) {
        StringBuilder sb = new StringBuilder();
        appendToken(sb, dto.getName());
        appendToken(sb, dto.getBrand());
        SmartphoneSpecDto s = dto.getSpecs();
        if (s != null) {
            appendToken(sb, s.getModel());
            appendToken(sb, s.getModelNumber());
            appendToken(sb, s.getVariant());
            appendToken(sb, s.getRam());
            appendToken(sb, s.getStorage());
            appendToken(sb, s.getColor());
            appendToken(sb, s.getNetworkType());
            appendToken(sb, s.getProcessor());
            appendToken(sb, s.getChipset());
            appendToken(sb, s.getOperatingSystem());
        }
        return sb.toString();
    }

    private void appendToken(StringBuilder sb, String val) {
        if (hasText(val)) {
            sb.append(' ').append(val);
        }
    }

    private String normalizeSearchText(String input) {
        if (input == null) return "";
        String lower = input.toLowerCase(Locale.ROOT).replace("-", " ");
        lower = COMPACT_UNIT_PATTERN.matcher(lower).replaceAll("$1$2");
        return lower.replaceAll("\\s+", " ").trim();
    }

    private boolean matchesFilters(
            SmartphoneProductDto dto,
            String brand,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            String ram,
            String storage,
            String network,
            String displayType,
            BigDecimal minDisplaySize,
            Integer minRefreshRate,
            Integer minBattery,
            Integer minChargingSpeed,
            String os,
            String color,
            Integer launchYear,
            String processor,
            String rearCamera,
            String frontCamera,
            Boolean inStockOnly) {

        SmartphoneSpecDto s = dto.getSpecs();

        if (hasText(brand) && !"all".equalsIgnoreCase(brand)) {
            Set<String> allowedBrands = Arrays.stream(brand.split(","))
                    .map(String::trim)
                    .filter(b -> !b.isEmpty())
                    .map(b -> b.toLowerCase(Locale.ROOT))
                    .collect(Collectors.toSet());
            if (dto.getBrand() == null || !allowedBrands.contains(dto.getBrand().toLowerCase(Locale.ROOT))) {
                return false;
            }
        }

        // Price filter: never treat catalogue-only products (lowestVerifiedPrice == null) as ₹0!
        if (minPrice != null || maxPrice != null) {
            if (dto.getLowestVerifiedPrice() == null) {
                return false;
            }
            if (minPrice != null && dto.getLowestVerifiedPrice().compareTo(minPrice) < 0) {
                return false;
            }
            if (maxPrice != null && dto.getLowestVerifiedPrice().compareTo(maxPrice) > 0) {
                return false;
            }
        }

        if (Boolean.TRUE.equals(inStockOnly)) {
            boolean hasInStock = dto.getOffers().stream().anyMatch(o -> Boolean.TRUE.equals(o.getInStock()));
            if (!hasInStock) return false;
        }

        if (hasText(ram) && !"all".equalsIgnoreCase(ram)) {
            String targetRam = normalizeCompact(ram);
            if (s == null || s.getRam() == null || !normalizeCompact(s.getRam()).equals(targetRam)) {
                return false;
            }
        }

        if (hasText(storage) && !"all".equalsIgnoreCase(storage)) {
            String targetStorage = normalizeCompact(storage);
            if (s == null || s.getStorage() == null || !normalizeCompact(s.getStorage()).equals(targetStorage)) {
                return false;
            }
        }

        if (hasText(network) && !"all".equalsIgnoreCase(network)) {
            if ("5G".equalsIgnoreCase(network.trim())) {
                if (s == null || (!Boolean.TRUE.equals(s.getFiveGSupport()) && !"5G".equalsIgnoreCase(s.getNetworkType()))) {
                    return false;
                }
            } else if ("4G".equalsIgnoreCase(network.trim())) {
                if (s == null || (s.getNetworkType() == null || !s.getNetworkType().toUpperCase(Locale.ROOT).contains("4G"))) {
                    return false;
                }
            }
        }

        if (hasText(displayType) && !"all".equalsIgnoreCase(displayType)) {
            if (s == null || s.getDisplayTechnology() == null
                    || !s.getDisplayTechnology().toLowerCase(Locale.ROOT).contains(displayType.trim().toLowerCase(Locale.ROOT))) {
                return false;
            }
        }

        if (minDisplaySize != null) {
            if (s == null || s.getDisplaySizeInches() == null || s.getDisplaySizeInches().compareTo(minDisplaySize) < 0) {
                return false;
            }
        }

        if (minRefreshRate != null) {
            if (s == null || s.getRefreshRateHz() == null || s.getRefreshRateHz() < minRefreshRate) {
                return false;
            }
        }

        if (minBattery != null) {
            if (s == null || s.getBatteryCapacityMah() == null || s.getBatteryCapacityMah() < minBattery) {
                return false;
            }
        }

        if (minChargingSpeed != null) {
            if (s == null || s.getWiredChargingW() == null || s.getWiredChargingW() < minChargingSpeed) {
                return false;
            }
        }

        if (hasText(os) && !"all".equalsIgnoreCase(os)) {
            if (s == null || s.getOperatingSystem() == null
                    || !s.getOperatingSystem().toLowerCase(Locale.ROOT).contains(os.trim().toLowerCase(Locale.ROOT))) {
                return false;
            }
        }

        if (hasText(color) && !"all".equalsIgnoreCase(color)) {
            if (s == null || s.getColor() == null
                    || !s.getColor().toLowerCase(Locale.ROOT).contains(color.trim().toLowerCase(Locale.ROOT))) {
                return false;
            }
        }

        if (launchYear != null) {
            if (s == null || !launchYear.equals(s.getLaunchYear())) {
                return false;
            }
        }

        if (hasText(processor) && !"all".equalsIgnoreCase(processor)) {
            if (s == null || s.getProcessor() == null
                    || !s.getProcessor().toLowerCase(Locale.ROOT).contains(processor.trim().toLowerCase(Locale.ROOT))) {
                return false;
            }
        }

        if (hasText(rearCamera) && !"all".equalsIgnoreCase(rearCamera)) {
            if (s == null || s.getRearCamera() == null
                    || !s.getRearCamera().toLowerCase(Locale.ROOT).contains(rearCamera.trim().toLowerCase(Locale.ROOT))) {
                return false;
            }
        }

        if (hasText(frontCamera) && !"all".equalsIgnoreCase(frontCamera)) {
            if (s == null || s.getFrontCamera() == null
                    || !s.getFrontCamera().toLowerCase(Locale.ROOT).contains(frontCamera.trim().toLowerCase(Locale.ROOT))) {
                return false;
            }
        }

        return true;
    }

    private void sortSmartphones(List<SmartphoneProductDto> list, String sortBy, String query) {
        switch (sortBy) {
            case "price_asc" -> list.sort(Comparator.comparing(
                    SmartphoneProductDto::getLowestVerifiedPrice,
                    Comparator.nullsLast(Comparator.naturalOrder())));
            case "price_desc" -> list.sort(Comparator.comparing(
                    SmartphoneProductDto::getLowestVerifiedPrice,
                    Comparator.nullsLast(Comparator.reverseOrder())));
            case "newest", "launch_year_desc" -> list.sort(Comparator.comparing(
                    (SmartphoneProductDto p) -> p.getSpecs() != null ? p.getSpecs().getLaunchYear() : null,
                    Comparator.nullsLast(Comparator.reverseOrder())));
            case "ram_desc" -> list.sort(Comparator.comparing(
                    (SmartphoneProductDto p) -> p.getSpecs() != null ? p.getSpecs().getRamGb() : null,
                    Comparator.nullsLast(Comparator.reverseOrder())));
            case "storage_desc" -> list.sort(Comparator.comparing(
                    (SmartphoneProductDto p) -> p.getSpecs() != null ? p.getSpecs().getStorageGb() : null,
                    Comparator.nullsLast(Comparator.reverseOrder())));
            case "display_desc" -> list.sort(Comparator.comparing(
                    (SmartphoneProductDto p) -> p.getSpecs() != null ? p.getSpecs().getDisplaySizeInches() : null,
                    Comparator.nullsLast(Comparator.reverseOrder())));
            case "battery_desc" -> list.sort(Comparator.comparing(
                    (SmartphoneProductDto p) -> p.getSpecs() != null ? p.getSpecs().getBatteryCapacityMah() : null,
                    Comparator.nullsLast(Comparator.reverseOrder())));
            default -> list.sort(Comparator.comparingDouble((SmartphoneProductDto p) -> relevanceScore(p, query)).reversed());
        }
    }

    private double relevanceScore(SmartphoneProductDto p, String query) {
        double score = 0.0;
        if (hasText(query)) {
            String qNorm = normalizeSearchText(query);
            String nameNorm = normalizeSearchText(p.getName());
            if (nameNorm.equals(qNorm)) score += 100.0;
            else if (nameNorm.startsWith(qNorm)) score += 60.0;
            else if (nameNorm.contains(qNorm)) score += 40.0;
        }
        if (p.getVerifiedOfferCount() > 0) score += 50.0 + Math.min(10.0, p.getVerifiedOfferCount() * 2.0);
        Integer year = p.getSpecs() != null ? p.getSpecs().getLaunchYear() : null;
        if (year != null) {
            if (year >= 2023) score += 40.0 + (year - 2023) * 5.0;
            else if (year >= 2020) score += 20.0 + (year - 2020) * 4.0;
            else if (year <= 2016) score -= 15.0;
        } else {
            String lower = p.getName() != null ? p.getName().toLowerCase(Locale.ROOT) : "";
            if (lower.contains("iphone 16") || lower.contains("iphone 15") || lower.contains("s25")
                    || lower.contains("s24") || lower.contains("pixel 9") || lower.contains("pixel 8")
                    || lower.contains("oneplus 13") || lower.contains("oneplus 12")
                    || lower.contains("nothing phone") || lower.contains("xiaomi 14")) {
                score += 35.0;
            }
        }
        if (p.getSpecs() != null && (p.getSpecs().getRamGb() != null || p.getSpecs().getStorageGb() != null)) {
            score += 5.0;
        }
        return score;
    }

    private SmartphoneFacetsDto buildFacets(List<SmartphoneProductDto> all) {
        return SmartphoneFacetsDto.builder()
                .brands(countFacet(all, SmartphoneProductDto::getBrand))
                .ramOptions(countFacet(all, p -> p.getSpecs() != null ? p.getSpecs().getRam() : null))
                .storageOptions(countFacet(all, p -> p.getSpecs() != null ? p.getSpecs().getStorage() : null))
                .networkOptions(countFacet(all, p -> p.getSpecs() != null ? p.getSpecs().getNetworkType() : null))
                .displayTypes(countFacet(all, p -> p.getSpecs() != null ? p.getSpecs().getDisplayTechnology() : null))
                .refreshRates(countFacet(all, p -> p.getSpecs() != null && p.getSpecs().getRefreshRateHz() != null
                        ? p.getSpecs().getRefreshRateHz() + "Hz" : null))
                .operatingSystems(countFacet(all, p -> p.getSpecs() != null ? p.getSpecs().getOperatingSystem() : null))
                .colors(countFacet(all, p -> p.getSpecs() != null ? p.getSpecs().getColor() : null))
                .launchYears(countFacet(all, p -> p.getSpecs() != null && p.getSpecs().getLaunchYear() != null
                        ? String.valueOf(p.getSpecs().getLaunchYear()) : null))
                .processors(countFacet(all, p -> p.getSpecs() != null ? p.getSpecs().getProcessor() : null))
                .priceRanges(buildPriceRanges(all))
                .build();
    }

    private List<SmartphoneFacetsDto.FacetValueCount> countFacet(
            List<SmartphoneProductDto> items,
            Function<SmartphoneProductDto, String> extractor) {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (SmartphoneProductDto item : items) {
            String val = extractor.apply(item);
            if (hasText(val)) {
                counts.merge(val.trim(), 1L, Long::sum);
            }
        }
        return counts.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed().thenComparing(Map.Entry::getKey))
                .map(e -> SmartphoneFacetsDto.FacetValueCount.builder()
                        .value(e.getKey())
                        .count(e.getValue())
                        .build())
                .collect(Collectors.toList());
    }

    private List<SmartphoneFacetsDto.PriceRangeBucket> buildPriceRanges(List<SmartphoneProductDto> items) {
        List<SmartphoneFacetsDto.PriceRangeBucket> buckets = List.of(
                bucket("under-10k", "Under ₹10,000", 0L, 9999L),
                bucket("10k-15k", "₹10,000 – ₹15,000", 10000L, 15000L),
                bucket("15k-20k", "₹15,000 – ₹20,000", 15001L, 20000L),
                bucket("20k-30k", "₹20,000 – ₹30,000", 20001L, 30000L),
                bucket("30k-40k", "₹30,000 – ₹40,000", 30001L, 40000L),
                bucket("40k-60k", "₹40,000 – ₹60,000", 40001L, 60000L),
                bucket("60k-80k", "₹60,000 – ₹80,000", 60001L, 80000L),
                bucket("80k-100k", "₹80,000 – ₹1,00,000", 80001L, 100000L),
                bucket("above-100k", "Above ₹1,00,000", 100001L, null)
        );
        for (SmartphoneProductDto item : items) {
            BigDecimal price = item.getLowestVerifiedPrice();
            if (price == null) continue;
            long pVal = price.longValue();
            for (SmartphoneFacetsDto.PriceRangeBucket b : buckets) {
                boolean geMin = b.getMinPrice() == null || pVal >= b.getMinPrice();
                boolean leMax = b.getMaxPrice() == null || pVal <= b.getMaxPrice();
                if (geMin && leMax) {
                    b.setCount(b.getCount() + 1);
                    break;
                }
            }
        }
        return buckets;
    }

    private SmartphoneFacetsDto.PriceRangeBucket bucket(String id, String label, Long min, Long max) {
        return SmartphoneFacetsDto.PriceRangeBucket.builder()
                .id(id).label(label).minPrice(min).maxPrice(max).count(0L).build();
    }

    private String normalizeBrand(String rawBrand, String name) {
        if (hasText(rawBrand)) {
            String cleaned = rawBrand.trim()
                    .replaceAll("(?i)\\s+(Electronics|Group|Inc\\.?|LLC|Corporation|Corp\\.?|Co\\.?|Ltd\\.?|Technology|Mobile)$", "")
                    .trim();
            if (attributeExtractor != null) {
                String n = attributeExtractor.normalizeBrand(cleaned);
                if (!"Generic".equalsIgnoreCase(n)) return n;
            }
            return cleaned;
        }
        if (hasText(name) && attributeExtractor != null) {
            String firstWord = name.trim().split("\\s+")[0];
            String n = attributeExtractor.normalizeBrand(firstWord);
            if (!"Generic".equalsIgnoreCase(n)) return n;
        }
        return null;
    }

    private String buildStrictCanonicalKey(String brand, String model, String variant, String ram, String storage, String modelNumber, String color) {
        List<String> parts = new ArrayList<>();
        addSlugPart(parts, brand);
        addSlugPart(parts, model);
        addSlugPart(parts, variant);
        addSlugPart(parts, ram);
        addSlugPart(parts, storage);
        addSlugPart(parts, modelNumber);
        addSlugPart(parts, color);
        return parts.isEmpty() ? null : String.join("_", parts);
    }

    private void addSlugPart(List<String> parts, String raw) {
        if (!hasText(raw)) return;
        String slug = raw.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        if (!slug.isEmpty() && !parts.contains(slug)) {
            parts.add(slug);
        }
    }

    private String normalizeCompact(String s) {
        return s == null ? "" : s.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
    }

    private Integer parseGb(String raw) {
        if (!hasText(raw)) return null;
        Matcher m = NUMBER_PATTERN.matcher(raw);
        if (m.find()) {
            try {
                return (int) Math.round(Double.parseDouble(m.group(1)));
            } catch (NumberFormatException ignored) {
            }
        }
        return null;
    }

    private Integer parseStorageGb(String raw) {
        if (!hasText(raw)) return null;
        Matcher m = NUMBER_PATTERN.matcher(raw);
        if (m.find()) {
            try {
                int val = (int) Math.round(Double.parseDouble(m.group(1)));
                if (raw.toUpperCase(Locale.ROOT).contains("TB")) {
                    return val * 1024;
                }
                return val;
            } catch (NumberFormatException ignored) {
            }
        }
        return null;
    }

    private String firstNonBlank(String... values) {
        for (String v : values) {
            if (hasText(v)) return v.trim();
        }
        return null;
    }

    private boolean hasText(String s) {
        return s != null && !s.isBlank();
    }
}
