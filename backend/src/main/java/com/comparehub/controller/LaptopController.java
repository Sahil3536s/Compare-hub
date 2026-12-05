package com.comparehub.controller;

import com.comparehub.dto.*;
import com.comparehub.service.LaptopCatalogueService;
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
@RequestMapping("/api/laptops")
@RequiredArgsConstructor
public class LaptopController {

    private final LaptopCatalogueService laptopCatalogueService;

    @GetMapping
    public ResponseEntity<?> searchLaptops(
            @RequestParam(name = "q", required = false, defaultValue = "") String query,
            @RequestParam(name = "brand", required = false) String brand,
            @RequestParam(name = "minPrice", required = false) BigDecimal minPrice,
            @RequestParam(name = "maxPrice", required = false) BigDecimal maxPrice,
            @RequestParam(name = "processorManufacturer", required = false) String processorManufacturer,
            @RequestParam(name = "processorFamily", required = false) String processorFamily,
            @RequestParam(name = "ramGb", required = false) Integer ramGb,
            @RequestParam(name = "storageGb", required = false) Integer storageGb,
            @RequestParam(name = "storageType", required = false) String storageType,
            @RequestParam(name = "gpuType", required = false) String gpuType,
            @RequestParam(name = "gpuModel", required = false) String gpuModel,
            @RequestParam(name = "minScreenSize", required = false) BigDecimal minScreenSize,
            @RequestParam(name = "displayResolution", required = false) String displayResolution,
            @RequestParam(name = "minRefreshRate", required = false) Integer minRefreshRate,
            @RequestParam(name = "os", required = false) String os,
            @RequestParam(name = "maxWeightKg", required = false) BigDecimal maxWeightKg,
            @RequestParam(name = "touchscreen", required = false) Boolean touchscreen,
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

        LaptopSearchResponseDto response = laptopCatalogueService.searchLaptops(
                sanitizeQuery(query), brand, minPrice, maxPrice,
                processorManufacturer, processorFamily, ramGb, storageGb, storageType,
                gpuType, gpuModel, minScreenSize, displayResolution, minRefreshRate,
                os, maxWeightKg, touchscreen, inStockOnly, sortBy, page, pageSize);

        return ResponseEntity.ok(response);
    }

    @GetMapping("/{id}")
    public ResponseEntity<LaptopProductDto> getLaptopDetail(@PathVariable("id") Long id) {
        return ResponseEntity.ok(laptopCatalogueService.getLaptopById(id));
    }

    @GetMapping("/compare")
    public ResponseEntity<?> compareLaptops(@RequestParam(name = "ids") List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "At least one laptop id is required"));
        }
        return ResponseEntity.ok(laptopCatalogueService.compareLaptops(ids));
    }

    @GetMapping("/recommendations")
    public ResponseEntity<List<LaptopProductDto>> recommendLaptops(
            @RequestParam(name = "maxBudget", required = false) BigDecimal maxBudget,
            @RequestParam(name = "brand", required = false) String brand,
            @RequestParam(name = "processorManufacturer", required = false) String processorManufacturer,
            @RequestParam(name = "minRamGb", required = false) Integer minRamGb,
            @RequestParam(name = "minStorageGb", required = false) Integer minStorageGb,
            @RequestParam(name = "requireDedicatedGpu", required = false, defaultValue = "false") Boolean requireDedicatedGpu,
            @RequestParam(name = "maxWeightKg", required = false) BigDecimal maxWeightKg,
            @RequestParam(name = "requireTouchscreen", required = false, defaultValue = "false") Boolean requireTouchscreen,
            @RequestParam(name = "limit", required = false, defaultValue = "6") int limit) {

        return ResponseEntity.ok(laptopCatalogueService.recommendLaptops(
                maxBudget, brand, processorManufacturer, minRamGb, minStorageGb,
                requireDedicatedGpu, maxWeightKg, requireTouchscreen, limit));
    }

    @GetMapping("/sources")
    public ResponseEntity<List<Map<String, Object>>> getCatalogueSources() {
        return ResponseEntity.ok(laptopCatalogueService.getCatalogueSourceStatuses());
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'INTERNAL_OPS')")
    @PostMapping("/catalogue/sync")
    public ResponseEntity<Map<String, Object>> syncCatalogue(
            @RequestParam(name = "q", required = false, defaultValue = "") String query,
            @RequestParam(name = "limit", required = false, defaultValue = "25") int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 50));
        return ResponseEntity.ok(laptopCatalogueService.syncFromExternalSources(sanitizeQuery(query), safeLimit));
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'INTERNAL_OPS')")
    @PostMapping("/catalogue/import")
    public ResponseEntity<Map<String, Object>> importCatalogue(
            @Valid @RequestBody List<LaptopCatalogueEntryDto> entries) {
        return ResponseEntity.ok(laptopCatalogueService.importCatalogue(entries));
    }

    private String sanitizeQuery(String q) {
        if (q == null) return "";
        String sanitized = q.replaceAll("<[^>]*>", "").replaceAll("[\\p{Cntrl}]", " ").trim();
        return sanitized.length() > 150 ? sanitized.substring(0, 150).trim() : sanitized;
    }
}
