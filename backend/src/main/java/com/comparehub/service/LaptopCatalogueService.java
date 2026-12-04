package com.comparehub.service;

import com.comparehub.dto.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

public interface LaptopCatalogueService {

    LaptopProductDto upsertLaptop(LaptopCatalogueEntryDto entry);

    Map<String, Object> importCatalogue(List<LaptopCatalogueEntryDto> entries);

    Map<String, Object> syncFromExternalSources(String query, int limit);

    List<Map<String, Object>> getCatalogueSourceStatuses();

    LaptopSearchResponseDto searchLaptops(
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
            int pageSize);

    LaptopProductDto getLaptopById(Long id);

    LaptopComparisonDto compareLaptops(List<Long> productIds);

    List<LaptopProductDto> recommendLaptops(
            BigDecimal maxBudget,
            String brand,
            String processorManufacturer,
            Integer minRamGb,
            Integer minStorageGb,
            Boolean requireDedicatedGpu,
            BigDecimal maxWeightKg,
            Boolean requireTouchscreen,
            int limit);

    LaptopSpecDto toSpecDto(com.comparehub.model.LaptopSpec spec);

    LaptopProductDto toProductDto(com.comparehub.model.Product product);
}
