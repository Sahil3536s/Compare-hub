package com.comparehub.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LaptopFacetsDto {

    @Builder.Default
    private List<FacetValueCount> brands = new ArrayList<>();

    @Builder.Default
    private List<FacetValueCount> processorManufacturers = new ArrayList<>();

    @Builder.Default
    private List<FacetValueCount> processorModels = new ArrayList<>();

    @Builder.Default
    private List<FacetValueCount> ramOptions = new ArrayList<>();

    @Builder.Default
    private List<FacetValueCount> storageOptions = new ArrayList<>();

    @Builder.Default
    private List<FacetValueCount> storageTypes = new ArrayList<>();

    @Builder.Default
    private List<FacetValueCount> gpuTypes = new ArrayList<>();

    @Builder.Default
    private List<FacetValueCount> gpuModels = new ArrayList<>();

    @Builder.Default
    private List<FacetValueCount> screenSizes = new ArrayList<>();

    @Builder.Default
    private List<FacetValueCount> displayResolutions = new ArrayList<>();

    @Builder.Default
    private List<FacetValueCount> refreshRates = new ArrayList<>();

    @Builder.Default
    private List<FacetValueCount> operatingSystems = new ArrayList<>();

    @Builder.Default
    private List<FacetValueCount> launchYears = new ArrayList<>();

    @Builder.Default
    private List<PriceRangeBucket> priceRanges = new ArrayList<>();

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class FacetValueCount {
        private String value;
        private long count;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PriceRangeBucket {
        private String id;
        private String label;
        private Long minPrice;
        private Long maxPrice;
        private long count;
    }
}
