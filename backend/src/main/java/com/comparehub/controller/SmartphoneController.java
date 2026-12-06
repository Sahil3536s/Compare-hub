package com.comparehub.controller;

import com.comparehub.dto.*;
import com.comparehub.service.SmartphoneCatalogueService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/smartphones")
@RequiredArgsConstructor
public class SmartphoneController {

    private final SmartphoneCatalogueService smartphoneCatalogueService;

    @GetMapping
    public ResponseEntity<?> searchSmartphones(
            @RequestParam(name = "q", required = false, defaultValue = "") String query,
            @RequestParam(name = "brand", required = false) String brand,
            @RequestParam(name = "minPrice", required = false) BigDecimal minPrice,
            @RequestParam(name = "maxPrice", required = false) BigDecimal maxPrice,
            @RequestParam(name = "ram", required = false) String ram,
            @RequestParam(name = "storage", required = false) String storage,
            @RequestParam(name = "network", required = false) String network,
            @RequestParam(name = "displayType", required = false) String displayType,
            @RequestParam(name = "minDisplaySize", required = false) BigDecimal minDisplaySize,
            @RequestParam(name = "minRefreshRate", required = false) Integer minRefreshRate,
            @RequestParam(name = "minBattery", required = false) Integer minBattery,
            @RequestParam(name = "minChargingSpeed", required = false) Integer minChargingSpeed,
            @RequestParam(name = "os", required = false) String os,
            @RequestParam(name = "color", required = false) String color,
            @RequestParam(name = "launchYear", required = false) Integer launchYear,
            @RequestParam(name = "processor", required = false) String processor,
            @RequestParam(name = "rearCamera", required = false) String rearCamera,
            @RequestParam(name = "frontCamera", required = false) String frontCamera,
            @RequestParam(name = "inStock", required = false) Boolean inStockOnly,
            @RequestParam(name = "sortBy", required = false, defaultValue = "relevance") String sortBy,
            @RequestParam(name = "page", required = false, defaultValue = "1") int page,
            @RequestParam(name = "pageSize", required = false, defaultValue = "20") int pageSize) {

        if (minPrice != null && minPrice.compareTo(BigDecimal.ZERO) < 0) {
            return ResponseEntity.badRequest().body(Map.of("error", "minPrice cannot be negative"));
        }
        if (maxPrice != null && maxPrice.compareTo(BigDecimal.ZERO) < 0) {
            return ResponseEntity.badRequest().body(Map.of("error", "maxPrice cannot be negative"));
        }
        if (minPrice != null && maxPrice != null && minPrice.compareTo(maxPrice) > 0) {
            return ResponseEntity.badRequest().body(Map.of("error", "minPrice cannot exceed maxPrice"));
        }
        if (page < 1) {
            return ResponseEntity.badRequest().body(Map.of("error", "page must be >= 1"));
        }
        if (pageSize < 1 || pageSize > 100) {
            return ResponseEntity.badRequest().body(Map.of("error", "pageSize must be between 1 and 100"));
        }

        String sanitizedQuery = sanitizeQuery(query);
        SmartphoneSearchResponseDto response = smartphoneCatalogueService.searchSmartphones(
                sanitizedQuery, brand, minPrice, maxPrice, ram, storage, network,
                displayType, minDisplaySize, minRefreshRate, minBattery, minChargingSpeed,
                os, color, launchYear, processor, rearCamera, frontCamera, inStockOnly,
                sortBy, page, pageSize);

        return ResponseEntity.ok(response);
    }

    @GetMapping("/compare")
    public ResponseEntity<?> compareSmartphones(@RequestParam(name = "ids") List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "At least one smartphone id is required"));
        }
        SmartphoneComparisonDto comparison = smartphoneCatalogueService.compareSmartphones(ids);
        return ResponseEntity.ok(comparison);
    }

    @GetMapping("/recommendations")
    public ResponseEntity<List<SmartphoneProductDto>> recommendSmartphones(
            @RequestParam(name = "maxBudget", required = false) BigDecimal maxBudget,
            @RequestParam(name = "brand", required = false) String brand,
            @RequestParam(name = "minRamGb", required = false) Integer minRamGb,
            @RequestParam(name = "minStorageGb", required = false) Integer minStorageGb,
            @RequestParam(name = "minDisplaySize", required = false) BigDecimal minDisplaySize,
            @RequestParam(name = "minBatteryMah", required = false) Integer minBatteryMah,
            @RequestParam(name = "prioritizeCamera", required = false, defaultValue = "false") Boolean prioritizeCamera,
            @RequestParam(name = "prioritizePerformance", required = false, defaultValue = "false") Boolean prioritizePerformance,
            @RequestParam(name = "require5G", required = false, defaultValue = "false") Boolean require5G,
            @RequestParam(name = "limit", required = false, defaultValue = "6") int limit) {

        List<SmartphoneProductDto> recs = smartphoneCatalogueService.recommendSmartphones(
                maxBudget, brand, minRamGb, minStorageGb, minDisplaySize, minBatteryMah,
                prioritizeCamera, prioritizePerformance, require5G, limit);
        return ResponseEntity.ok(recs);
    }

    @GetMapping("/sources")
    public ResponseEntity<List<Map<String, Object>>> getCatalogueSources() {
        return ResponseEntity.ok(smartphoneCatalogueService.getCatalogueSourceStatuses());
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'INTERNAL_OPS')")
    @PostMapping("/catalogue/sync")
    public ResponseEntity<Map<String, Object>> syncCatalogue(
            @RequestParam(name = "q", required = false, defaultValue = "") String query,
            @RequestParam(name = "limit", required = false, defaultValue = "25") int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 50));
        return ResponseEntity.ok(smartphoneCatalogueService.syncFromExternalSources(sanitizeQuery(query), safeLimit));
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'INTERNAL_OPS')")
    @PostMapping("/catalogue/import")
    public ResponseEntity<Map<String, Object>> importCatalogue(
            @Valid @RequestBody List<SmartphoneCatalogueEntryDto> entries) {
        return ResponseEntity.ok(smartphoneCatalogueService.importCatalogue(entries));
    }

    private String sanitizeQuery(String q) {
        if (q == null) return "";
        String sanitized = q.replaceAll("<[^>]*>", "").replaceAll("[\\p{Cntrl}]", " ").trim();
        return sanitized.length() > 150 ? sanitized.substring(0, 150).trim() : sanitized;
    }
}
