package com.comparehub.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SmartphoneSearchResponseDto {

    private String query;
    private String sortBy;
    private int page;
    private int pageSize;
    private long totalItems;
    private int totalPages;
    private boolean hasMore;

    @Builder.Default
    private List<SmartphoneProductDto> items = new ArrayList<>();

    private SmartphoneFacetsDto facets;

    private List<Map<String, Object>> catalogueSources;
    private String statusMessage;
}
