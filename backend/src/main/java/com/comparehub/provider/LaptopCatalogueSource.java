package com.comparehub.provider;

import com.comparehub.dto.LaptopCatalogueEntryDto;

import java.util.List;
import java.util.Map;

/**
 * Integration boundary for legitimate laptop catalogue data sources
 * (open knowledge graphs like Wikidata CC0, manufacturer feeds, or licensed spec APIs).
 */
public interface LaptopCatalogueSource {

    String getSourceName();

    boolean isConfigured();

    String getLicenseInfo();

    String getAttributionRequirement();

    Map<String, Object> getStatusMetadata();

    List<LaptopCatalogueEntryDto> fetchLaptops(String query, int limit);

    default List<LaptopCatalogueEntryDto> fetchLaptops(String query, int limit, int offset) {
        return fetchLaptops(query, limit);
    }
}
