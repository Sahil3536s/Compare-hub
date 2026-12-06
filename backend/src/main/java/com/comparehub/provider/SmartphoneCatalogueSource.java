package com.comparehub.provider;

import com.comparehub.dto.SmartphoneCatalogueEntryDto;

import java.util.List;
import java.util.Map;

/**
 * Integration boundary for legitimate smartphone catalogue data sources
 * (manufacturer feeds, open knowledge graphs like Wikidata CC0, or licensed spec APIs).
 */
public interface SmartphoneCatalogueSource {

    String getSourceName();

    boolean isConfigured();

    String getLicenseInfo();

    String getAttributionRequirement();

    Map<String, Object> getStatusMetadata();

    List<SmartphoneCatalogueEntryDto> fetchSmartphones(String query, int limit);

    default List<SmartphoneCatalogueEntryDto> fetchSmartphones(String query, int limit, int offset) {
        return fetchSmartphones(query, limit);
    }
}
