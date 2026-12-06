package com.comparehub.provider.impl;

import com.comparehub.dto.LaptopCatalogueEntryDto;
import com.comparehub.provider.LaptopCatalogueSource;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Credential-gated integration boundary for TechSpecs API (laptops).
 * Inactive unless TECHSPECS_API_KEY (app.catalogue.techspecs.api-key) is configured.
 */
@Slf4j
@Component
public class TechSpecsLaptopCatalogueSource implements LaptopCatalogueSource {

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    @Value("${app.catalogue.techspecs.enabled:true}")
    private boolean enabled = true;

    @Value("${app.catalogue.techspecs.api-key:}")
    private String apiKey = "";

    @Value("${app.catalogue.techspecs.api-url:https://api.techspecs.io/v5}")
    private String apiUrl = "https://api.techspecs.io/v5";

    @Autowired
    public TechSpecsLaptopCatalogueSource(RestClient restClient, ObjectMapper objectMapper) {
        this.restClient = restClient;
        this.objectMapper = objectMapper;
    }

    @Override
    public String getSourceName() {
        return "TECHSPECS";
    }

    @Override
    public boolean isConfigured() {
        return enabled && apiKey != null && !apiKey.isBlank() && restClient != null;
    }

    @Override
    public String getLicenseInfo() {
        return "Commercial / Free Tier (10 req/hr) via TechSpecs API";
    }

    @Override
    public String getAttributionRequirement() {
        return "TechSpecs API (Bearer token required via TECHSPECS_API_KEY)";
    }

    @Override
    public Map<String, Object> getStatusMetadata() {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("source", getSourceName());
        meta.put("configured", isConfigured());
        meta.put("requiresCredentials", true);
        meta.put("requiredEnvVar", "TECHSPECS_API_KEY");
        meta.put("license", getLicenseInfo());
        meta.put("attribution", getAttributionRequirement());
        return meta;
    }

    @Override
    public List<LaptopCatalogueEntryDto> fetchLaptops(String query, int limit) {
        if (!isConfigured() || query == null || query.isBlank()) {
            return List.of();
        }
        try {
            String url = apiUrl + "/products/search?query=" + URLEncoder.encode(query.trim(), StandardCharsets.UTF_8)
                    + "&category=Laptops";
            String response = restClient.get()
                    .uri(url)
                    .header("Authorization", "Bearer " + apiKey.trim())
                    .header("Accept", "application/json")
                    .retrieve()
                    .body(String.class);

            if (response == null || response.isBlank()) return List.of();
            JsonNode items = objectMapper.readTree(response).path("data");
            if (!items.isArray()) return List.of();

            List<LaptopCatalogueEntryDto> results = new ArrayList<>();
            for (JsonNode item : items) {
                if (results.size() >= limit) break;
                String id = item.path("id").asText("").trim();
                String name = item.path("name").asText("").trim();
                String brand = item.path("brand").asText("").trim();
                if (name.isBlank()) continue;

                results.add(LaptopCatalogueEntryDto.builder()
                        .name(name)
                        .brand(brand.isBlank() ? null : brand)
                        .model(name)
                        .imageUrl(item.path("image").asText(null))
                        .productSource(getSourceName())
                        .sourceProductId(id.isBlank() ? null : id)
                        .verificationStatus("SOURCE_ATTRIBUTED")
                        .build());
            }
            return results;
        } catch (Exception e) {
            log.warn("TechSpecs laptop API fetch failed: {}", e.getMessage());
            return List.of();
        }
    }
}
