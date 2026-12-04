package com.comparehub.service.impl;

import com.comparehub.dto.*;
import com.comparehub.exception.ResourceNotFoundException;
import com.comparehub.model.LaptopSpec;
import com.comparehub.model.MerchantOffer;
import com.comparehub.model.Product;
import com.comparehub.provider.LaptopCatalogueSource;
import com.comparehub.repository.LaptopSpecRepository;
import com.comparehub.repository.ProductRepository;
import com.comparehub.service.LaptopCatalogueService;
import com.comparehub.service.OfferVerificationPolicy;
import com.comparehub.service.ProductAttributeExtractor;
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
public class LaptopCatalogueServiceImpl implements LaptopCatalogueService {

    public static final String CATEGORY_LAPTOPS = "Laptops";
    private static final String NOT_AVAILABLE = "Not available";

    private static final Pattern NUMBER_PATTERN = Pattern.compile("(\\d+(?:\\.\\d+)?)");
    private static final Pattern COMPACT_UNIT_PATTERN = Pattern.compile("(\\d+)\\s+(gb|tb|hz|kg|wh|w)\\b", Pattern.CASE_INSENSITIVE);

    private static final List<String> PRIORITY_LAPTOP_QUERIES = List.of(
            "MacBook", "ThinkPad", "XPS", "Zenbook", "Spectre",
            "Surface Laptop", "Yoga", "Inspiron", "Pavilion", "IdeaPad"
    );

    private static final Set<String> LAPTOP_FAMILY_SIGNALS = Set.of(
            "laptop", "notebook", "ultrabook", "macbook", "thinkpad", "ideapad", "yoga",
            "zenbook", "vivobook", "rog", "xps", "inspiron", "latitude", "alienware",
            "pavilion", "spectre", "envy", "elitebook", "omen", "surface laptop",
            "chromebook", "matebook", "aspire", "predator", "swift", "gram"
    );

    private static final Set<String> NON_LAPTOP_KEYWORDS = Set.of(
            "desktop", "imac", "mac mini", "mac studio", "mac pro", "monitor", "smartphone",
            "iphone", "ipad", "galaxy tab", "smartwatch", "watch", "earbuds", "airpods",
            "headphones", "charger", "adapter", "backpack", "sleeve", "keyboard", "mouse",
            "cooling pad", "docking station", "cable", "power bank", "motherboard", "printer",
            "scanner", "projector", "television", "router", "prototype"
    );

    private enum UpsertOutcome {
        INSERTED, UPDATED, SKIPPED_DUPLICATE, REJECTED
    }

    private record UpsertResult(UpsertOutcome outcome, LaptopProductDto product) {}

    private final ProductRepository productRepository;
    private final LaptopSpecRepository laptopSpecRepository;
    private final ProductAttributeExtractor attributeExtractor;
    private final List<LaptopCatalogueSource> catalogueSources;

    @Override
    @Transactional
    public LaptopProductDto upsertLaptop(LaptopCatalogueEntryDto entry) {
        UpsertResult res = upsertLaptopWithOutcome(entry);
        if (res.outcome() == UpsertOutcome.REJECTED) {
            throw new IllegalArgumentException("Entry rejected: cannot be confidently classified as a laptop");
        }
        return res.product();
    }

    private UpsertResult upsertLaptopWithOutcome(LaptopCatalogueEntryDto entry) {
        if (entry == null || !hasText(entry.getName())) {
            return new UpsertResult(UpsertOutcome.REJECTED, null);
        }

        String normalizedBrand = normalizeBrand(entry.getBrand(), entry.getName());
        if (!isValidLaptopEntry(entry, normalizedBrand)) {
            return new UpsertResult(UpsertOutcome.REJECTED, null);
        }

        ProductAttributesDto extracted = attributeExtractor != null
                ? attributeExtractor.extractAttributes(entry.getName(), normalizedBrand, CATEGORY_LAPTOPS)
                : null;

        String model = firstNonBlank(entry.getModel(), extracted != null ? extracted.getModel() : null, entry.getName().trim());
        String modelNumber = firstNonBlank(entry.getModelNumber(), extracted != null ? extracted.getModelNumber() : null);
        Integer ramGb = entry.getRamGb() != null ? entry.getRamGb() : parseGb(extracted != null ? extracted.getRam() : null);
        Integer storageGb = entry.getStorageGb() != null ? entry.getStorageGb() : parseStorageGb(extracted != null ? extracted.getStorage() : null);
        String processorModel = firstNonBlank(entry.getProcessorModel(), extracted != null ? extracted.getProcessor() : null);
        String processorMfg = firstNonBlank(entry.getProcessorManufacturer(), inferProcessorManufacturer(processorModel));

        String canonicalKey = buildStrictCanonicalKey(
                normalizedBrand, model, entry.getProductGeneration(), processorModel,
                ramGb, storageGb, entry.getStorageType(), entry.getScreenSizeInches(), modelNumber);

        Optional<LaptopSpec> existingSpec = Optional.empty();
        if (hasText(entry.getProductSource()) && hasText(entry.getSourceProductId())) {
            existingSpec = laptopSpecRepository.findByProductSourceAndSourceProductId(
                    entry.getProductSource().trim(), entry.getSourceProductId().trim());
        }
        if (existingSpec.isEmpty() && canonicalKey != null) {
            existingSpec = laptopSpecRepository.findByCanonicalKey(canonicalKey);
        }

        Product product;
        LaptopSpec spec;
        boolean isNew = false;
        boolean updated = false;

        if (existingSpec.isPresent()) {
            spec = existingSpec.get();
            product = spec.getProduct();
        } else {
            Optional<Product> existingByName = productRepository.findFirstByNameIgnoreCase(entry.getName().trim());
            if (existingByName.isPresent() && isLaptopCategory(existingByName.get().getCategory())) {
                Product matched = existingByName.get();
                product = matched;
                spec = laptopSpecRepository.findByProductId(matched.getId())
                        .orElseGet(() -> LaptopSpec.builder().product(matched).build());
                if (spec.getId() == null) updated = true;
            } else {
                isNew = true;
                product = Product.builder()
                        .name(entry.getName().trim())
                        .brand(normalizedBrand)
                        .category(CATEGORY_LAPTOPS)
                        .imageUrl(entry.getImageUrl())
                        .offers(new ArrayList<>())
                        .build();
                product = productRepository.save(product);
                spec = LaptopSpec.builder().product(product).build();
            }
        }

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

        // Merge LaptopSpec non-destructively
        if (!hasText(spec.getCanonicalKey()) && hasText(canonicalKey)) { spec.setCanonicalKey(canonicalKey); updated = true; }
        if (!hasText(spec.getModel()) && hasText(model)) { spec.setModel(model); updated = true; }
        if (!hasText(spec.getModelNumber()) && hasText(modelNumber)) { spec.setModelNumber(modelNumber); updated = true; }
        if (!hasText(spec.getProductGeneration()) && hasText(entry.getProductGeneration())) { spec.setProductGeneration(entry.getProductGeneration()); updated = true; }
        if (spec.getLaunchYear() == null && entry.getLaunchYear() != null) { spec.setLaunchYear(entry.getLaunchYear()); updated = true; }
        if (!hasText(spec.getProductType()) && hasText(entry.getProductType())) { spec.setProductType(entry.getProductType()); updated = true; }

        if (!hasText(spec.getProcessorManufacturer()) && hasText(processorMfg)) { spec.setProcessorManufacturer(processorMfg); updated = true; }
        if (!hasText(spec.getProcessorModel()) && hasText(processorModel)) { spec.setProcessorModel(processorModel); updated = true; }
        if (!hasText(spec.getProcessorGeneration()) && hasText(entry.getProcessorGeneration())) { spec.setProcessorGeneration(entry.getProcessorGeneration()); updated = true; }
        if (spec.getCpuCores() == null && entry.getCpuCores() != null) { spec.setCpuCores(entry.getCpuCores()); updated = true; }
        if (spec.getPerformanceCores() == null && entry.getPerformanceCores() != null) { spec.setPerformanceCores(entry.getPerformanceCores()); updated = true; }
        if (spec.getEfficiencyCores() == null && entry.getEfficiencyCores() != null) { spec.setEfficiencyCores(entry.getEfficiencyCores()); updated = true; }
        if (spec.getBaseFrequencyGhz() == null && entry.getBaseFrequencyGhz() != null) { spec.setBaseFrequencyGhz(entry.getBaseFrequencyGhz()); updated = true; }
        if (spec.getMaxFrequencyGhz() == null && entry.getMaxFrequencyGhz() != null) { spec.setMaxFrequencyGhz(entry.getMaxFrequencyGhz()); updated = true; }

        if (!hasText(spec.getGpuManufacturer()) && hasText(entry.getGpuManufacturer())) { spec.setGpuManufacturer(entry.getGpuManufacturer()); updated = true; }
        if (!hasText(spec.getGpuModel()) && hasText(entry.getGpuModel())) { spec.setGpuModel(entry.getGpuModel()); updated = true; }
        if (!hasText(spec.getGpuType()) && hasText(entry.getGpuType())) { spec.setGpuType(entry.getGpuType()); updated = true; }
        if (spec.getGpuMemoryGb() == null && entry.getGpuMemoryGb() != null) { spec.setGpuMemoryGb(entry.getGpuMemoryGb()); updated = true; }

        if (spec.getRamGb() == null && ramGb != null) { spec.setRamGb(ramGb); updated = true; }
        if (!hasText(spec.getRamType()) && hasText(entry.getRamType())) { spec.setRamType(entry.getRamType()); updated = true; }
        if (spec.getRamUpgradeable() == null && entry.getRamUpgradeable() != null) { spec.setRamUpgradeable(entry.getRamUpgradeable()); updated = true; }
        if (spec.getMaxRamGb() == null && entry.getMaxRamGb() != null) { spec.setMaxRamGb(entry.getMaxRamGb()); updated = true; }
        if (spec.getStorageGb() == null && storageGb != null) { spec.setStorageGb(storageGb); updated = true; }
        if (!hasText(spec.getStorageType()) && hasText(entry.getStorageType())) { spec.setStorageType(entry.getStorageType()); updated = true; }
        if (!hasText(spec.getStorageInterface()) && hasText(entry.getStorageInterface())) { spec.setStorageInterface(entry.getStorageInterface()); updated = true; }

        if (spec.getScreenSizeInches() == null && entry.getScreenSizeInches() != null) { spec.setScreenSizeInches(entry.getScreenSizeInches()); updated = true; }
        if (!hasText(spec.getDisplayResolution()) && hasText(entry.getDisplayResolution())) { spec.setDisplayResolution(entry.getDisplayResolution()); updated = true; }
        if (!hasText(spec.getDisplayTechnology()) && hasText(entry.getDisplayTechnology())) { spec.setDisplayTechnology(entry.getDisplayTechnology()); updated = true; }
        if (spec.getRefreshRateHz() == null && entry.getRefreshRateHz() != null) { spec.setRefreshRateHz(entry.getRefreshRateHz()); updated = true; }
        if (spec.getBrightnessNits() == null && entry.getBrightnessNits() != null) { spec.setBrightnessNits(entry.getBrightnessNits()); updated = true; }
        if (spec.getTouchscreen() == null && entry.getTouchscreen() != null) { spec.setTouchscreen(entry.getTouchscreen()); updated = true; }
        if (!hasText(spec.getColorGamut()) && hasText(entry.getColorGamut())) { spec.setColorGamut(entry.getColorGamut()); updated = true; }

        if (spec.getBatteryCapacityWh() == null && entry.getBatteryCapacityWh() != null) { spec.setBatteryCapacityWh(entry.getBatteryCapacityWh()); updated = true; }
        if (!hasText(spec.getClaimedBatteryLife()) && hasText(entry.getClaimedBatteryLife())) { spec.setClaimedBatteryLife(entry.getClaimedBatteryLife()); updated = true; }
        if (!hasText(spec.getBatteryLifeSource()) && hasText(entry.getBatteryLifeSource())) { spec.setBatteryLifeSource(entry.getBatteryLifeSource()); updated = true; }
        if (spec.getWeightKg() == null && entry.getWeightKg() != null) { spec.setWeightKg(entry.getWeightKg()); updated = true; }
        if (!hasText(spec.getDimensions()) && hasText(entry.getDimensions())) { spec.setDimensions(entry.getDimensions()); updated = true; }
        if (spec.getChargingPowerW() == null && entry.getChargingPowerW() != null) { spec.setChargingPowerW(entry.getChargingPowerW()); updated = true; }

        if (!hasText(spec.getWifiStandard()) && hasText(entry.getWifiStandard())) { spec.setWifiStandard(entry.getWifiStandard()); updated = true; }
        if (!hasText(spec.getBluetoothVersion()) && hasText(entry.getBluetoothVersion())) { spec.setBluetoothVersion(entry.getBluetoothVersion()); updated = true; }
        if (spec.getUsbAPorts() == null && entry.getUsbAPorts() != null) { spec.setUsbAPorts(entry.getUsbAPorts()); updated = true; }
        if (spec.getUsbCPorts() == null && entry.getUsbCPorts() != null) { spec.setUsbCPorts(entry.getUsbCPorts()); updated = true; }
        if (spec.getThunderboltPorts() == null && entry.getThunderboltPorts() != null) { spec.setThunderboltPorts(entry.getThunderboltPorts()); updated = true; }
        if (!hasText(spec.getHdmiPort()) && hasText(entry.getHdmiPort())) { spec.setHdmiPort(entry.getHdmiPort()); updated = true; }
        if (spec.getEthernetPort() == null && entry.getEthernetPort() != null) { spec.setEthernetPort(entry.getEthernetPort()); updated = true; }
        if (spec.getAudioJack() == null && entry.getAudioJack() != null) { spec.setAudioJack(entry.getAudioJack()); updated = true; }
        if (spec.getSdCardReader() == null && entry.getSdCardReader() != null) { spec.setSdCardReader(entry.getSdCardReader()); updated = true; }

        if (!hasText(spec.getOperatingSystem()) && hasText(entry.getOperatingSystem())) { spec.setOperatingSystem(entry.getOperatingSystem()); updated = true; }
        if (!hasText(spec.getOsVersion()) && hasText(entry.getOsVersion())) { spec.setOsVersion(entry.getOsVersion()); updated = true; }
        if (!hasText(spec.getManufacturerWarranty()) && hasText(entry.getManufacturerWarranty())) { spec.setManufacturerWarranty(entry.getManufacturerWarranty()); updated = true; }

        if (!hasText(spec.getProductSource()) && hasText(entry.getProductSource())) { spec.setProductSource(entry.getProductSource()); updated = true; }
        if (!hasText(spec.getSourceProductId()) && hasText(entry.getSourceProductId())) { spec.setSourceProductId(entry.getSourceProductId()); updated = true; }
        if (!hasText(spec.getSourceUrl()) && hasText(entry.getSourceUrl())) { spec.setSourceUrl(entry.getSourceUrl()); updated = true; }
        if (hasText(entry.getVerificationStatus()) && "UNVERIFIED".equals(spec.getVerificationStatus())) {
            spec.setVerificationStatus(entry.getVerificationStatus());
            updated = true;
        }
        if (spec.getLastVerifiedAt() == null && entry.getLastVerifiedAt() != null) {
            spec.setLastVerifiedAt(entry.getLastVerifiedAt());
            updated = true;
        }

        if (isNew || updated) {
            spec = laptopSpecRepository.save(spec);
            product.setLaptopSpec(spec);
        }

        UpsertOutcome outcome = isNew ? UpsertOutcome.INSERTED
                : (updated ? UpsertOutcome.UPDATED : UpsertOutcome.SKIPPED_DUPLICATE);
        return new UpsertResult(outcome, toProductDto(product));
    }

    private boolean isValidLaptopEntry(LaptopCatalogueEntryDto entry, String normalizedBrand) {
        String name = entry.getName().trim();
        if (name.matches("^Q\\d+$") || name.length() < 3) {
            return false;
        }
        String lower = name.toLowerCase(Locale.ROOT);
        for (String banned : NON_LAPTOP_KEYWORDS) {
            if (lower.matches(".*\\b" + Pattern.quote(banned) + "\\b.*")) {
                return false;
            }
        }
        // Reject standalone "tablet" unless it is a known convertible laptop line (e.g. ThinkPad X61 Tablet)
        if (lower.matches(".*\\btablet\\b.*") && !hasLaptopFamilySignal(lower)) {
            return false;
        }
        boolean hasBrand = hasText(normalizedBrand) && !"Generic".equalsIgnoreCase(normalizedBrand);
        return hasBrand || hasLaptopFamilySignal(lower);
    }

    private boolean hasLaptopFamilySignal(String lower) {
        for (String sig : LAPTOP_FAMILY_SIGNALS) {
            if (lower.contains(sig)) return true;
        }
        return false;
    }

    @Override
    @Transactional
    public Map<String, Object> importCatalogue(List<LaptopCatalogueEntryDto> entries) {
        int fetchedCount = entries != null ? entries.size() : 0;
        int insertedCount = 0;
        int updatedCount = 0;
        int skippedDuplicateCount = 0;
        int rejectedCount = 0;
        int failedCount = 0;
        List<Long> ids = new ArrayList<>();

        if (entries != null) {
            for (LaptopCatalogueEntryDto entry : entries) {
                try {
                    UpsertResult res = upsertLaptopWithOutcome(entry);
                    switch (res.outcome()) {
                        case INSERTED -> { insertedCount++; if (res.product() != null) ids.add(res.product().getId()); }
                        case UPDATED -> { updatedCount++; if (res.product() != null) ids.add(res.product().getId()); }
                        case SKIPPED_DUPLICATE -> { skippedDuplicateCount++; if (res.product() != null) ids.add(res.product().getId()); }
                        case REJECTED -> rejectedCount++;
                    }
                } catch (Exception e) {
                    failedCount++;
                    log.warn("Failed importing laptop entry '{}': {}", entry != null ? entry.getName() : "null", e.getMessage());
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

        List<String> queriesToRun = hasText(query) ? List.of(query.trim()) : PRIORITY_LAPTOP_QUERIES;
        int perQueryLimit = hasText(query) ? Math.max(1, Math.min(limit, 50)) : Math.max(2, Math.min(5, limit / 4 + 1));

        if (catalogueSources != null) {
            for (LaptopCatalogueSource source : catalogueSources) {
                if (!source.isConfigured()) {
                    sourcesSkipped.add(source.getSourceName());
                    continue;
                }
                sourcesUsed.add(source.getSourceName());
                for (int i = 0; i < queriesToRun.size(); i++) {
                    String q = queriesToRun.get(i);
                    List<LaptopCatalogueEntryDto> fetched = source.fetchLaptops(q, perQueryLimit, 0);
                    fetchedCount += fetched.size();
                    for (LaptopCatalogueEntryDto entry : fetched) {
                        try {
                            UpsertResult res = upsertLaptopWithOutcome(entry);
                            switch (res.outcome()) {
                                case INSERTED -> insertedCount++;
                                case UPDATED -> updatedCount++;
                                case SKIPPED_DUPLICATE -> skippedDuplicateCount++;
                                case REJECTED -> rejectedCount++;
                            }
                        } catch (Exception e) {
                            failedCount++;
                            log.warn("Failed syncing laptop entry '{}': {}", entry != null ? entry.getName() : "null", e.getMessage());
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
                .map(LaptopCatalogueSource::getStatusMetadata)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public LaptopSearchResponseDto searchLaptops(
            String query,
            String brand,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            String processorManufacturer,
            String processorFamily,
            Integer ramGb,
            Integer storageGb,
            String storageType,
            String gpuType,
            String gpuModel,
            BigDecimal minScreenSize,
            String displayResolution,
            Integer minRefreshRate,
            String os,
            BigDecimal maxWeightKg,
            Boolean touchscreen,
            Boolean inStockOnly,
            String sortBy,
            int page,
            int pageSize) {

        int safePage = Math.max(1, page);
        int safePageSize = Math.max(1, Math.min(pageSize, 100));
        String safeSort = hasText(sortBy) ? sortBy.trim().toLowerCase(Locale.ROOT) : "relevance";

        List<LaptopProductDto> allDtos = productRepository.findAllLaptopsWithSpecsAndOffers()
                .stream()
                .map(this::toProductDto)
                .collect(Collectors.toList());

        LaptopFacetsDto facets = buildFacets(allDtos);

        String cleanQuery = query != null ? query.trim() : "";
        List<LaptopProductDto> matched = allDtos.stream()
                .filter(dto -> matchesQuery(dto, cleanQuery))
                .filter(dto -> matchesFilters(dto, brand, minPrice, maxPrice, processorManufacturer, processorFamily,
                        ramGb, storageGb, storageType, gpuType, gpuModel, minScreenSize, displayResolution,
                        minRefreshRate, os, maxWeightKg, touchscreen, inStockOnly))
                .collect(Collectors.toList());

        sortLaptops(matched, safeSort, cleanQuery);

        long totalItems = matched.size();
        int totalPages = totalItems == 0 ? 1 : (int) Math.ceil((double) totalItems / safePageSize);
        int fromIndex = Math.min((safePage - 1) * safePageSize, matched.size());
        int toIndex = Math.min(fromIndex + safePageSize, matched.size());
        List<LaptopProductDto> paged = matched.subList(fromIndex, toIndex);

        String statusMessage = paged.isEmpty()
                ? (allDtos.isEmpty()
                    ? "Laptop catalogue is currently empty. Sync from an authorized catalogue source or import laptop records."
                    : "No laptops matched the selected search or filter criteria.")
                : "Showing " + paged.size() + " of " + totalItems + " laptops";

        return LaptopSearchResponseDto.builder()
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
    public LaptopProductDto getLaptopById(Long id) {
        Product product = productRepository.findByIdWithSpecsAndOffers(id)
                .orElseThrow(() -> new ResourceNotFoundException("Laptop not found with id: " + id));
        if (!isLaptopCategory(product.getCategory())) {
            throw new ResourceNotFoundException("Product " + id + " is not in the Laptops category");
        }
        return toProductDto(product);
    }

    @Override
    @Transactional(readOnly = true)
    public LaptopComparisonDto compareLaptops(List<Long> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            throw new IllegalArgumentException("At least one laptop ID is required for comparison");
        }
        List<Long> uniqueIds = productIds.stream().distinct().limit(4).collect(Collectors.toList());
        List<Product> products = productRepository.findAllByIdInWithLaptopSpecsAndOffers(uniqueIds);
        if (products.isEmpty()) {
            throw new ResourceNotFoundException("No laptops found for the provided IDs");
        }

        Map<Long, LaptopProductDto> byId = products.stream()
                .map(this::toProductDto)
                .collect(Collectors.toMap(LaptopProductDto::getId, Function.identity(), (a, b) -> a));

        List<LaptopProductDto> ordered = uniqueIds.stream()
                .map(byId::get)
                .filter(Objects::nonNull)
                .collect(Collectors.toList());

        List<LaptopComparisonDto.ComparisonRow> rows = new ArrayList<>();
        addRow(rows, "Identity", "Brand", "brand", ordered, LaptopProductDto::getBrand);
        addRow(rows, "Identity", "Model", "model", ordered, p -> p.getSpecs() != null ? p.getSpecs().getModel() : null);
        addRow(rows, "Identity", "Launch Year", "launchYear", ordered,
                p -> p.getSpecs() != null && p.getSpecs().getLaunchYear() != null ? String.valueOf(p.getSpecs().getLaunchYear()) : null);
        addRow(rows, "Pricing", "Lowest Verified Price", "price", ordered,
                p -> p.getLowestVerifiedPrice() != null ? "₹" + p.getLowestVerifiedPrice().stripTrailingZeros().toPlainString() : null);
        addRow(rows, "Pricing", "Verified Offers", "offerCount", ordered,
                p -> p.getVerifiedOfferCount() > 0 ? p.getVerifiedOfferCount() + " offer(s)" : "No verified offers available");

        addRow(rows, "Processor", "Processor", "processor", ordered, p -> p.getSpecs() != null ? p.getSpecs().getProcessorModel() : null);
        addRow(rows, "Processor", "CPU Generation", "cpuGen", ordered, p -> p.getSpecs() != null ? p.getSpecs().getProcessorGeneration() : null);
        addRow(rows, "Processor", "CPU Cores", "cpuCores", ordered,
                p -> p.getSpecs() != null && p.getSpecs().getCpuCores() != null ? p.getSpecs().getCpuCores() + " cores" : null);

        addRow(rows, "Graphics", "GPU", "gpu", ordered, p -> p.getSpecs() != null ? p.getSpecs().getGpuModel() : null);
        addRow(rows, "Graphics", "GPU Type", "gpuType", ordered, p -> p.getSpecs() != null ? p.getSpecs().getGpuType() : null);

        addRow(rows, "Memory & Storage", "RAM", "ram", ordered,
                p -> p.getSpecs() != null && p.getSpecs().getRamGb() != null
                        ? p.getSpecs().getRamGb() + "GB" + (hasText(p.getSpecs().getRamType()) ? " " + p.getSpecs().getRamType() : "")
                        : null);
        addRow(rows, "Memory & Storage", "Storage", "storage", ordered,
                p -> p.getSpecs() != null && p.getSpecs().getStorageGb() != null
                        ? formatStorage(p.getSpecs().getStorageGb()) + (hasText(p.getSpecs().getStorageType()) ? " " + p.getSpecs().getStorageType() : "")
                        : null);

        addRow(rows, "Display", "Display", "display", ordered, p -> {
            if (p.getSpecs() == null) return null;
            List<String> parts = new ArrayList<>();
            if (p.getSpecs().getScreenSizeInches() != null) parts.add(p.getSpecs().getScreenSizeInches() + "\"");
            if (hasText(p.getSpecs().getDisplayResolution())) parts.add(p.getSpecs().getDisplayResolution());
            if (hasText(p.getSpecs().getDisplayTechnology())) parts.add(p.getSpecs().getDisplayTechnology());
            return parts.isEmpty() ? null : String.join(" · ", parts);
        });
        addRow(rows, "Display", "Refresh Rate", "refreshRate", ordered,
                p -> p.getSpecs() != null && p.getSpecs().getRefreshRateHz() != null ? p.getSpecs().getRefreshRateHz() + " Hz" : null);

        addRow(rows, "Battery & Physical", "Battery", "battery", ordered,
                p -> p.getSpecs() != null && p.getSpecs().getBatteryCapacityWh() != null ? p.getSpecs().getBatteryCapacityWh() + " Wh" : null);
        addRow(rows, "Battery & Physical", "Weight", "weight", ordered,
                p -> p.getSpecs() != null && p.getSpecs().getWeightKg() != null ? p.getSpecs().getWeightKg() + " kg" : null);

        addRow(rows, "Connectivity & OS", "Ports", "ports", ordered, this::formatPortsSummary);
        addRow(rows, "Connectivity & OS", "Operating System", "os", ordered, p -> p.getSpecs() != null ? p.getSpecs().getOperatingSystem() : null);

        boolean anyDiff = rows.stream().anyMatch(LaptopComparisonDto.ComparisonRow::isDiffers);
        return LaptopComparisonDto.builder()
                .laptops(ordered)
                .rows(rows)
                .hasDifferences(anyDiff)
                .summary("Comparing " + ordered.size() + " laptop(s). Missing specifications are marked as 'Not available'.")
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public List<LaptopProductDto> recommendLaptops(
            BigDecimal maxBudget,
            String brand,
            String processorManufacturer,
            Integer minRamGb,
            Integer minStorageGb,
            Boolean requireDedicatedGpu,
            BigDecimal maxWeightKg,
            Boolean requireTouchscreen,
            int limit) {

        int safeLimit = Math.max(1, Math.min(limit, 20));
        List<LaptopProductDto> candidates = productRepository.findAllLaptopsWithSpecsAndOffers()
                .stream()
                .map(this::toProductDto)
                .collect(Collectors.toList());

        List<LaptopProductDto> scored = new ArrayList<>();
        for (LaptopProductDto dto : candidates) {
            LaptopSpecDto s = dto.getSpecs();
            if (hasText(brand) && !"all".equalsIgnoreCase(brand)
                    && (dto.getBrand() == null || !dto.getBrand().equalsIgnoreCase(brand.trim()))) {
                continue;
            }
            if (maxBudget != null) {
                if (dto.getLowestVerifiedPrice() == null || dto.getLowestVerifiedPrice().compareTo(maxBudget) > 0) {
                    continue;
                }
            }
            if (hasText(processorManufacturer) && !"all".equalsIgnoreCase(processorManufacturer)) {
                if (s == null || s.getProcessorManufacturer() == null
                        || !s.getProcessorManufacturer().equalsIgnoreCase(processorManufacturer.trim())) {
                    continue;
                }
            }
            if (minRamGb != null && (s == null || s.getRamGb() == null || s.getRamGb() < minRamGb)) {
                continue;
            }
            if (minStorageGb != null && (s == null || s.getStorageGb() == null || s.getStorageGb() < minStorageGb)) {
                continue;
            }
            if (Boolean.TRUE.equals(requireDedicatedGpu) && (s == null || !"Dedicated".equalsIgnoreCase(s.getGpuType()))) {
                continue;
            }
            if (maxWeightKg != null && (s == null || s.getWeightKg() == null || s.getWeightKg().compareTo(maxWeightKg) > 0)) {
                continue;
            }
            if (Boolean.TRUE.equals(requireTouchscreen) && (s == null || !Boolean.TRUE.equals(s.getTouchscreen()))) {
                continue;
            }

            double score = 0.0;
            List<String> reasons = new ArrayList<>();

            if (dto.getLowestVerifiedPrice() != null) {
                score += 25.0;
                if (maxBudget != null) {
                    reasons.add("Verified lowest price ₹" + dto.getLowestVerifiedPrice().stripTrailingZeros().toPlainString()
                            + " fits within ₹" + maxBudget.stripTrailingZeros().toPlainString() + " budget");
                } else {
                    reasons.add("Verified retailer offer available from " + dto.getCheapestMerchant());
                }
            } else {
                reasons.add("Catalogue match (no verified retailer offers available yet)");
            }

            if (s != null) {
                if (s.getRamGb() != null) {
                    score += Math.min(20.0, s.getRamGb() * 0.8);
                    reasons.add(s.getRamGb() + "GB RAM verified");
                }
                if (s.getStorageGb() != null) {
                    score += Math.min(15.0, s.getStorageGb() / 256.0 * 4.0);
                    reasons.add(formatStorage(s.getStorageGb()) + (hasText(s.getStorageType()) ? " " + s.getStorageType() : "") + " storage");
                }
                if (hasText(s.getProcessorModel())) {
                    score += 10.0;
                    reasons.add("Processor: " + s.getProcessorModel());
                }
                if ("Dedicated".equalsIgnoreCase(s.getGpuType()) && hasText(s.getGpuModel())) {
                    score += 15.0;
                    reasons.add("Dedicated GPU (" + s.getGpuModel() + ") suitable for GPU-accelerated workloads");
                }
                if (s.getWeightKg() != null && s.getWeightKg().compareTo(new BigDecimal("1.50")) <= 0) {
                    score += 10.0;
                    reasons.add("Lightweight " + s.getWeightKg() + " kg portability");
                }
            }

            dto.setRecommendationScore(Math.round(score * 10.0) / 10.0);
            dto.setRecommendationReasons(reasons);
            scored.add(dto);
        }

        scored.sort(Comparator.comparing(LaptopProductDto::getRecommendationScore, Comparator.nullsLast(Comparator.reverseOrder())));
        return scored.stream().limit(safeLimit).collect(Collectors.toList());
    }

    @Override
    public LaptopSpecDto toSpecDto(LaptopSpec s) {
        if (s == null) return null;
        return LaptopSpecDto.builder()
                .canonicalKey(s.getCanonicalKey())
                .model(s.getModel())
                .modelNumber(s.getModelNumber())
                .productGeneration(s.getProductGeneration())
                .launchYear(s.getLaunchYear())
                .productType(s.getProductType())
                .processorManufacturer(s.getProcessorManufacturer())
                .processorModel(s.getProcessorModel())
                .processorGeneration(s.getProcessorGeneration())
                .cpuCores(s.getCpuCores())
                .performanceCores(s.getPerformanceCores())
                .efficiencyCores(s.getEfficiencyCores())
                .baseFrequencyGhz(s.getBaseFrequencyGhz())
                .maxFrequencyGhz(s.getMaxFrequencyGhz())
                .gpuManufacturer(s.getGpuManufacturer())
                .gpuModel(s.getGpuModel())
                .gpuType(s.getGpuType())
                .gpuMemoryGb(s.getGpuMemoryGb())
                .ramGb(s.getRamGb())
                .ramType(s.getRamType())
                .ramUpgradeable(s.getRamUpgradeable())
                .maxRamGb(s.getMaxRamGb())
                .storageGb(s.getStorageGb())
                .storageType(s.getStorageType())
                .storageInterface(s.getStorageInterface())
                .screenSizeInches(s.getScreenSizeInches())
                .displayResolution(s.getDisplayResolution())
                .displayTechnology(s.getDisplayTechnology())
                .refreshRateHz(s.getRefreshRateHz())
                .brightnessNits(s.getBrightnessNits())
                .touchscreen(s.getTouchscreen())
                .colorGamut(s.getColorGamut())
                .batteryCapacityWh(s.getBatteryCapacityWh())
                .claimedBatteryLife(s.getClaimedBatteryLife())
                .batteryLifeSource(s.getBatteryLifeSource())
                .weightKg(s.getWeightKg())
                .dimensions(s.getDimensions())
                .chargingPowerW(s.getChargingPowerW())
                .wifiStandard(s.getWifiStandard())
                .bluetoothVersion(s.getBluetoothVersion())
                .usbAPorts(s.getUsbAPorts())
                .usbCPorts(s.getUsbCPorts())
                .thunderboltPorts(s.getThunderboltPorts())
                .hdmiPort(s.getHdmiPort())
                .ethernetPort(s.getEthernetPort())
                .audioJack(s.getAudioJack())
                .sdCardReader(s.getSdCardReader())
                .operatingSystem(s.getOperatingSystem())
                .osVersion(s.getOsVersion())
                .manufacturerWarranty(s.getManufacturerWarranty())
                .productSource(s.getProductSource())
                .sourceProductId(s.getSourceProductId())
                .sourceUrl(s.getSourceUrl())
                .verificationStatus(s.getVerificationStatus())
                .lastVerifiedAt(s.getLastVerifiedAt())
                .build();
    }

    @Override
    public LaptopProductDto toProductDto(Product product) {
        LaptopSpecDto specDto = toSpecDto(product.getLaptopSpec());
        if (specDto == null && attributeExtractor != null) {
            ProductAttributesDto extracted = attributeExtractor.extractAttributes(
                    product.getName(), product.getBrand(), product.getCategory());
            if (extracted != null) {
                specDto = LaptopSpecDto.builder()
                        .canonicalKey(extracted.getCanonicalKey())
                        .model(extracted.getModel())
                        .modelNumber(extracted.getModelNumber())
                        .processorModel(extracted.getProcessor())
                        .processorManufacturer(inferProcessorManufacturer(extracted.getProcessor()))
                        .ramGb(parseGb(extracted.getRam()))
                        .storageGb(parseStorageGb(extracted.getStorage()))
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

        return LaptopProductDto.builder()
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
            List<LaptopComparisonDto.ComparisonRow> rows,
            String section, String label, String key,
            List<LaptopProductDto> laptops,
            Function<LaptopProductDto, String> extractor) {
        Map<Long, String> values = new LinkedHashMap<>();
        Set<String> distinct = new HashSet<>();
        for (LaptopProductDto laptop : laptops) {
            String val = extractor.apply(laptop);
            if (hasText(val)) {
                values.put(laptop.getId(), val.trim());
                distinct.add(val.trim().toLowerCase(Locale.ROOT));
            } else {
                values.put(laptop.getId(), NOT_AVAILABLE);
            }
        }
        rows.add(LaptopComparisonDto.ComparisonRow.builder()
                .section(section).label(label).key(key)
                .differs(distinct.size() > 1).values(values).build());
    }

    private String formatPortsSummary(LaptopProductDto p) {
        LaptopSpecDto s = p.getSpecs();
        if (s == null) return null;
        List<String> parts = new ArrayList<>();
        if (s.getThunderboltPorts() != null) parts.add(s.getThunderboltPorts() + "x Thunderbolt");
        if (s.getUsbCPorts() != null) parts.add(s.getUsbCPorts() + "x USB-C");
        if (s.getUsbAPorts() != null) parts.add(s.getUsbAPorts() + "x USB-A");
        if (hasText(s.getHdmiPort())) parts.add("HDMI " + s.getHdmiPort());
        if (Boolean.TRUE.equals(s.getEthernetPort())) parts.add("Ethernet");
        if (Boolean.TRUE.equals(s.getSdCardReader())) parts.add("SD Reader");
        if (Boolean.TRUE.equals(s.getAudioJack())) parts.add("3.5mm Audio");
        return parts.isEmpty() ? null : String.join(", ", parts);
    }

    private boolean matchesQuery(LaptopProductDto dto, String query) {
        if (!hasText(query)) return true;
        String normQ = normalizeSearchText(query);
        String searchable = normalizeSearchText(buildSearchableText(dto));
        if (searchable.contains(normQ)) return true;
        for (String token : normQ.split("\\s+")) {
            if (!token.isBlank() && !searchable.contains(token)) return false;
        }
        return true;
    }

    private String buildSearchableText(LaptopProductDto dto) {
        StringBuilder sb = new StringBuilder();
        appendToken(sb, dto.getName());
        appendToken(sb, dto.getBrand());
        LaptopSpecDto s = dto.getSpecs();
        if (s != null) {
            appendToken(sb, s.getModel());
            appendToken(sb, s.getModelNumber());
            appendToken(sb, s.getProductGeneration());
            appendToken(sb, s.getProcessorManufacturer());
            appendToken(sb, s.getProcessorModel());
            appendToken(sb, s.getProcessorGeneration());
            appendToken(sb, s.getGpuModel());
            appendToken(sb, s.getGpuType());
            if (s.getRamGb() != null) appendToken(sb, s.getRamGb() + "GB");
            if (s.getStorageGb() != null) appendToken(sb, formatStorage(s.getStorageGb()));
            appendToken(sb, s.getStorageType());
            appendToken(sb, s.getOperatingSystem());
        }
        return sb.toString();
    }

    private boolean matchesFilters(
            LaptopProductDto dto,
            String brand, BigDecimal minPrice, BigDecimal maxPrice,
            String processorManufacturer, String processorFamily,
            Integer ramGb, Integer storageGb, String storageType,
            String gpuType, String gpuModel, BigDecimal minScreenSize,
            String displayResolution, Integer minRefreshRate, String os,
            BigDecimal maxWeightKg, Boolean touchscreen, Boolean inStockOnly) {

        LaptopSpecDto s = dto.getSpecs();
        if (hasText(brand) && !"all".equalsIgnoreCase(brand)) {
            if (dto.getBrand() == null || !dto.getBrand().equalsIgnoreCase(brand.trim())) return false;
        }
        if (minPrice != null || maxPrice != null) {
            if (dto.getLowestVerifiedPrice() == null) return false;
            if (minPrice != null && dto.getLowestVerifiedPrice().compareTo(minPrice) < 0) return false;
            if (maxPrice != null && dto.getLowestVerifiedPrice().compareTo(maxPrice) > 0) return false;
        }
        if (Boolean.TRUE.equals(inStockOnly)) {
            if (dto.getOffers().stream().noneMatch(o -> Boolean.TRUE.equals(o.getInStock()))) return false;
        }
        if (hasText(processorManufacturer) && !"all".equalsIgnoreCase(processorManufacturer)) {
            if (s == null || s.getProcessorManufacturer() == null || !s.getProcessorManufacturer().equalsIgnoreCase(processorManufacturer.trim())) return false;
        }
        if (hasText(processorFamily) && !"all".equalsIgnoreCase(processorFamily)) {
            if (s == null || s.getProcessorModel() == null || !s.getProcessorModel().toLowerCase(Locale.ROOT).contains(processorFamily.trim().toLowerCase(Locale.ROOT))) return false;
        }
        if (ramGb != null) {
            if (s == null || !ramGb.equals(s.getRamGb())) return false;
        }
        if (storageGb != null) {
            if (s == null || !storageGb.equals(s.getStorageGb())) return false;
        }
        if (hasText(storageType) && !"all".equalsIgnoreCase(storageType)) {
            if (s == null || s.getStorageType() == null || !s.getStorageType().equalsIgnoreCase(storageType.trim())) return false;
        }
        if (hasText(gpuType) && !"all".equalsIgnoreCase(gpuType)) {
            if (s == null || s.getGpuType() == null || !s.getGpuType().equalsIgnoreCase(gpuType.trim())) return false;
        }
        if (hasText(gpuModel) && !"all".equalsIgnoreCase(gpuModel)) {
            if (s == null || s.getGpuModel() == null || !s.getGpuModel().toLowerCase(Locale.ROOT).contains(gpuModel.trim().toLowerCase(Locale.ROOT))) return false;
        }
        if (minScreenSize != null) {
            if (s == null || s.getScreenSizeInches() == null || s.getScreenSizeInches().compareTo(minScreenSize) < 0) return false;
        }
        if (hasText(displayResolution) && !"all".equalsIgnoreCase(displayResolution)) {
            if (s == null || s.getDisplayResolution() == null || !s.getDisplayResolution().equalsIgnoreCase(displayResolution.trim())) return false;
        }
        if (minRefreshRate != null) {
            if (s == null || s.getRefreshRateHz() == null || s.getRefreshRateHz() < minRefreshRate) return false;
        }
        if (hasText(os) && !"all".equalsIgnoreCase(os)) {
            if (s == null || s.getOperatingSystem() == null || !s.getOperatingSystem().toLowerCase(Locale.ROOT).contains(os.trim().toLowerCase(Locale.ROOT))) return false;
        }
        if (maxWeightKg != null) {
            if (s == null || s.getWeightKg() == null || s.getWeightKg().compareTo(maxWeightKg) > 0) return false;
        }
        if (Boolean.TRUE.equals(touchscreen)) {
            if (s == null || !Boolean.TRUE.equals(s.getTouchscreen())) return false;
        }
        return true;
    }

    private void sortLaptops(List<LaptopProductDto> list, String sortBy, String query) {
        switch (sortBy) {
            case "price_asc" -> list.sort(Comparator.comparing(LaptopProductDto::getLowestVerifiedPrice, Comparator.nullsLast(Comparator.naturalOrder())));
            case "price_desc" -> list.sort(Comparator.comparing(LaptopProductDto::getLowestVerifiedPrice, Comparator.nullsLast(Comparator.reverseOrder())));
            case "newest" -> list.sort(Comparator.comparing((LaptopProductDto p) -> p.getSpecs() != null ? p.getSpecs().getLaunchYear() : null, Comparator.nullsLast(Comparator.reverseOrder())));
            case "ram_desc" -> list.sort(Comparator.comparing((LaptopProductDto p) -> p.getSpecs() != null ? p.getSpecs().getRamGb() : null, Comparator.nullsLast(Comparator.reverseOrder())));
            case "storage_desc" -> list.sort(Comparator.comparing((LaptopProductDto p) -> p.getSpecs() != null ? p.getSpecs().getStorageGb() : null, Comparator.nullsLast(Comparator.reverseOrder())));
            case "screen_desc" -> list.sort(Comparator.comparing((LaptopProductDto p) -> p.getSpecs() != null ? p.getSpecs().getScreenSizeInches() : null, Comparator.nullsLast(Comparator.reverseOrder())));
            case "weight_asc" -> list.sort(Comparator.comparing((LaptopProductDto p) -> p.getSpecs() != null ? p.getSpecs().getWeightKg() : null, Comparator.nullsLast(Comparator.naturalOrder())));
            default -> list.sort(Comparator.comparingDouble((LaptopProductDto p) -> relevanceScore(p, query)).reversed());
        }
    }

    private double relevanceScore(LaptopProductDto p, String query) {
        double score = 0.0;
        if (hasText(query)) {
            String qNorm = normalizeSearchText(query);
            String nameNorm = normalizeSearchText(p.getName());
            if (nameNorm.equals(qNorm)) score += 100.0;
            else if (nameNorm.startsWith(qNorm)) score += 60.0;
            else if (nameNorm.contains(qNorm)) score += 40.0;
        }
        if (p.getVerifiedOfferCount() > 0) score += 20.0 + Math.min(10.0, p.getVerifiedOfferCount() * 2.0);
        if (p.getSpecs() != null && p.getSpecs().getLaunchYear() != null) {
            score += Math.max(0, p.getSpecs().getLaunchYear() - 2010);
        }
        return score;
    }

    private LaptopFacetsDto buildFacets(List<LaptopProductDto> all) {
        return LaptopFacetsDto.builder()
                .brands(countFacet(all, LaptopProductDto::getBrand))
                .processorManufacturers(countFacet(all, p -> p.getSpecs() != null ? p.getSpecs().getProcessorManufacturer() : null))
                .processorModels(countFacet(all, p -> p.getSpecs() != null ? p.getSpecs().getProcessorModel() : null))
                .ramOptions(countFacet(all, p -> p.getSpecs() != null && p.getSpecs().getRamGb() != null ? p.getSpecs().getRamGb() + "GB" : null))
                .storageOptions(countFacet(all, p -> p.getSpecs() != null && p.getSpecs().getStorageGb() != null ? formatStorage(p.getSpecs().getStorageGb()) : null))
                .storageTypes(countFacet(all, p -> p.getSpecs() != null ? p.getSpecs().getStorageType() : null))
                .gpuTypes(countFacet(all, p -> p.getSpecs() != null ? p.getSpecs().getGpuType() : null))
                .gpuModels(countFacet(all, p -> p.getSpecs() != null ? p.getSpecs().getGpuModel() : null))
                .screenSizes(countFacet(all, p -> p.getSpecs() != null && p.getSpecs().getScreenSizeInches() != null ? p.getSpecs().getScreenSizeInches() + "\"" : null))
                .displayResolutions(countFacet(all, p -> p.getSpecs() != null ? p.getSpecs().getDisplayResolution() : null))
                .refreshRates(countFacet(all, p -> p.getSpecs() != null && p.getSpecs().getRefreshRateHz() != null ? p.getSpecs().getRefreshRateHz() + "Hz" : null))
                .operatingSystems(countFacet(all, p -> p.getSpecs() != null ? p.getSpecs().getOperatingSystem() : null))
                .launchYears(countFacet(all, p -> p.getSpecs() != null && p.getSpecs().getLaunchYear() != null ? String.valueOf(p.getSpecs().getLaunchYear()) : null))
                .priceRanges(buildPriceRanges(all))
                .build();
    }

    private List<LaptopFacetsDto.FacetValueCount> countFacet(List<LaptopProductDto> items, Function<LaptopProductDto, String> extractor) {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (LaptopProductDto item : items) {
            String val = extractor.apply(item);
            if (hasText(val)) counts.merge(val.trim(), 1L, Long::sum);
        }
        return counts.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed().thenComparing(Map.Entry::getKey))
                .map(e -> LaptopFacetsDto.FacetValueCount.builder().value(e.getKey()).count(e.getValue()).build())
                .collect(Collectors.toList());
    }

    private List<LaptopFacetsDto.PriceRangeBucket> buildPriceRanges(List<LaptopProductDto> items) {
        List<LaptopFacetsDto.PriceRangeBucket> buckets = List.of(
                bucket("under-40k", "Under ₹40,000", 0L, 39999L),
                bucket("40k-60k", "₹40,000 – ₹60,000", 40000L, 60000L),
                bucket("60k-80k", "₹60,000 – ₹80,000", 60001L, 80000L),
                bucket("80k-120k", "₹80,000 – ₹1,20,000", 80001L, 120000L),
                bucket("120k-180k", "₹1,20,000 – ₹1,80,000", 120001L, 180000L),
                bucket("above-180k", "Above ₹1,80,000", 180001L, null)
        );
        for (LaptopProductDto item : items) {
            BigDecimal price = item.getLowestVerifiedPrice();
            if (price == null) continue;
            long pVal = price.longValue();
            for (LaptopFacetsDto.PriceRangeBucket b : buckets) {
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

    private LaptopFacetsDto.PriceRangeBucket bucket(String id, String label, Long min, Long max) {
        return LaptopFacetsDto.PriceRangeBucket.builder().id(id).label(label).minPrice(min).maxPrice(max).count(0L).build();
    }

    private String normalizeBrand(String rawBrand, String name) {
        if (hasText(rawBrand)) {
            String cleaned = rawBrand.trim()
                    .replaceAll("(?i)\\s+(Electronics|Group|Inc\\.?|LLC|Corporation|Corp\\.?|Co\\.?|Ltd\\.?|Technology|Technologies)$", "")
                    .trim();
            if ("Hewlett-Packard".equalsIgnoreCase(cleaned)) return "HP";
            if ("ASUSTeK Computer".equalsIgnoreCase(cleaned) || "ASUSTeK".equalsIgnoreCase(cleaned)) return "Asus";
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

    private String inferProcessorManufacturer(String processorModel) {
        if (!hasText(processorModel)) return null;
        String lower = processorModel.toLowerCase(Locale.ROOT);
        if (lower.contains("intel") || lower.contains("core i") || lower.contains("core ultra")) return "Intel";
        if (lower.contains("amd") || lower.contains("ryzen")) return "AMD";
        if (lower.contains("apple") || lower.matches(".*\\bm[1-5](?:\\s+(?:pro|max|ultra))?\\b.*")) return "Apple";
        if (lower.contains("snapdragon") || lower.contains("qualcomm")) return "Qualcomm";
        return null;
    }

    private String buildStrictCanonicalKey(
            String brand, String model, String generation, String processor,
            Integer ramGb, Integer storageGb, String storageType,
            BigDecimal screenSize, String modelNumber) {
        List<String> parts = new ArrayList<>();
        addSlugPart(parts, brand);
        addSlugPart(parts, model);
        addSlugPart(parts, generation);
        addSlugPart(parts, processor);
        if (ramGb != null) addSlugPart(parts, ramGb + "gb");
        if (storageGb != null) addSlugPart(parts, storageGb + "gb");
        addSlugPart(parts, storageType);
        if (screenSize != null) addSlugPart(parts, screenSize.stripTrailingZeros().toPlainString() + "in");
        addSlugPart(parts, modelNumber);
        return parts.isEmpty() ? null : String.join("_", parts);
    }

    private void addSlugPart(List<String> parts, String raw) {
        if (!hasText(raw)) return;
        String slug = raw.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        if (!slug.isEmpty() && !parts.contains(slug)) parts.add(slug);
    }

    private boolean isLaptopCategory(String cat) {
        if (cat == null) return false;
        String lower = cat.trim().toLowerCase(Locale.ROOT);
        return lower.equals("laptops") || lower.equals("laptops & computers");
    }

    private String formatStorage(int gb) {
        return gb >= 1024 && gb % 1024 == 0 ? (gb / 1024) + "TB" : gb + "GB";
    }

    private String normalizeSearchText(String input) {
        if (input == null) return "";
        String lower = input.toLowerCase(Locale.ROOT).replace("-", " ");
        lower = COMPACT_UNIT_PATTERN.matcher(lower).replaceAll("$1$2");
        return lower.replaceAll("\\s+", " ").trim();
    }

    private void appendToken(StringBuilder sb, String val) {
        if (hasText(val)) sb.append(' ').append(val);
    }

    private Integer parseGb(String raw) {
        if (!hasText(raw)) return null;
        Matcher m = NUMBER_PATTERN.matcher(raw);
        if (m.find()) {
            try { return (int) Math.round(Double.parseDouble(m.group(1))); } catch (NumberFormatException ignored) {}
        }
        return null;
    }

    private Integer parseStorageGb(String raw) {
        if (!hasText(raw)) return null;
        Matcher m = NUMBER_PATTERN.matcher(raw);
        if (m.find()) {
            try {
                int val = (int) Math.round(Double.parseDouble(m.group(1)));
                return raw.toUpperCase(Locale.ROOT).contains("TB") ? val * 1024 : val;
            } catch (NumberFormatException ignored) {}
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
