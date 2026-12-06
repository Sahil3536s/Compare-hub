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
public class SmartphoneFacetsDto {

    @Builder.Default
    private List<FacetValueCount> brands = new ArrayList<>();

    @Builder.Default
    private List<FacetValueCount> ramOptions = new ArrayList<>();

    @Builder.Default
    private List<FacetValueCount> storageOptions = new ArrayList<>();

    @Builder.Default
    private List<FacetValueCount> networkOptions = new ArrayList<>();

    @Builder.Default
    private List<FacetValueCount> displayTypes = new ArrayList<>();

    @Builder.Default
    private List<FacetValueCount> refreshRates = new ArrayList<>();

    @Builder.Default
    private List<FacetValueCount> operatingSystems = new ArrayList<>();

    @Builder.Default
    private List<FacetValueCount> colors = new ArrayList<>();

    @Builder.Default
    private List<FacetValueCount> launchYears = new ArrayList<>();

    @Builder.Default
    private List<FacetValueCount> processors = new ArrayList<>();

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
