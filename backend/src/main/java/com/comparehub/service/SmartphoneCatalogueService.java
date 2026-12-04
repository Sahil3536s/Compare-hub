package com.comparehub.service;

import com.comparehub.dto.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

public interface SmartphoneCatalogueService {

    SmartphoneProductDto upsertSmartphone(SmartphoneCatalogueEntryDto entry);

    Map<String, Object> importCatalogue(List<SmartphoneCatalogueEntryDto> entries);

    Map<String, Object> syncFromExternalSources(String query, int limit);

    List<Map<String, Object>> getCatalogueSourceStatuses();

    SmartphoneSearchResponseDto searchSmartphones(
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
            int pageSize);

    SmartphoneComparisonDto compareSmartphones(List<Long> productIds);

    List<SmartphoneProductDto> recommendSmartphones(
            BigDecimal maxBudget,
            String brand,
            Integer minRamGb,
            Integer minStorageGb,
            BigDecimal minDisplaySize,
            Integer minBatteryMah,
            Boolean prioritizeCamera,
            Boolean prioritizePerformance,
            Boolean require5G,
            int limit);

    SmartphoneSpecDto toSpecDto(com.comparehub.model.SmartphoneSpec spec);

    SmartphoneProductDto toProductDto(com.comparehub.model.Product product);
}
