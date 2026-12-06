package com.comparehub.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SmartphoneComparisonDto {

    @Builder.Default
    private List<SmartphoneProductDto> smartphones = new ArrayList<>();

    @Builder.Default
    private List<ComparisonRow> rows = new ArrayList<>();

    private boolean hasDifferences;
    private String summary;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ComparisonRow {
        private String section;
        private String label;
        private String key;
        private boolean differs;
        @Builder.Default
        private Map<Long, String> values = new LinkedHashMap<>();
    }
}
