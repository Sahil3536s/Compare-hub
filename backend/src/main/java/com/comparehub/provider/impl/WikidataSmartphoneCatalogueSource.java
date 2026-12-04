package com.comparehub.provider.impl;

import com.comparehub.dto.SmartphoneCatalogueEntryDto;
import com.comparehub.provider.SmartphoneCatalogueSource;
import com.comparehub.service.ProductAttributeExtractor;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Legitimate open-data smartphone catalogue adapter using Wikidata SPARQL (CC0 1.0 Public Domain).
 * Documentation: https://www.wikidata.org/wiki/Wikidata:SPARQL_query_service
 * Authentication: None required (uses polite User-Agent header per Wikimedia policy).
 * License: CC0 1.0 Universal (Public Domain).
 */
@Slf4j
@Component
public class WikidataSmartphoneCatalogueSource implements SmartphoneCatalogueSource {

    private static final Pattern YEAR_PATTERN = Pattern.compile("\\b(20[0-2][0-9])\\b");
    private static final Pattern NUMBER_PATTERN = Pattern.compile("(\\d+(?:\\.\\d+)?)");
    private static final Set<String> CONTRACT_MANUFACTURERS = Set.of(
            "foxconn", "pegatron", "wistron", "luxshare", "byd", "compal", "quanta"
    );

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final ProductAttributeExtractor attributeExtractor;

    @Value("${app.catalogue.wikidata.enabled:true}")
    private boolean enabled = true;

    @Value("${app.catalogue.wikidata.endpoint:https://query.wikidata.org/sparql}")
    private String sparqlEndpoint = "https://query.wikidata.org/sparql";

    @Autowired
    public WikidataSmartphoneCatalogueSource(
            RestClient restClient,
            ObjectMapper objectMapper,
            ProductAttributeExtractor attributeExtractor) {
        this.restClient = restClient;
        this.objectMapper = objectMapper;
        this.attributeExtractor = attributeExtractor;
    }

    @Override
    public String getSourceName() {
        return "WIKIDATA";
    }

    @Override
    public boolean isConfigured() {
        return enabled && restClient != null;
    }

    @Override
    public String getLicenseInfo() {
        return "CC0 1.0 Universal (Public Domain)";
    }

    @Override
    public String getAttributionRequirement() {
        return "Data sourced from Wikidata (https://www.wikidata.org)";
    }

    @Override
    public Map<String, Object> getStatusMetadata() {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("source", getSourceName());
        meta.put("configured", isConfigured());
        meta.put("requiresCredentials", false);
        meta.put("license", getLicenseInfo());
        meta.put("attribution", getAttributionRequirement());
        meta.put("endpoint", sparqlEndpoint);
        return meta;
    }

    @Override
    public List<SmartphoneCatalogueEntryDto> fetchSmartphones(String query, int limit) {
        return fetchSmartphones(query, limit, 0);
    }

    @Override
    public List<SmartphoneCatalogueEntryDto> fetchSmartphones(String query, int limit, int offset) {
        if (!isConfigured()) {
            return List.of();
        }
        int safeLimit = Math.max(1, Math.min(limit, 50));
        int safeOffset = Math.max(0, offset);
        String filterClause = buildFilterClause(query);

        String sparql = """
                SELECT DISTINCT ?item ?itemLabel ?brandLabel ?devLabel ?osLabel ?cpuLabel ?mass ?ramLabel ?inception ?image WHERE {
                  VALUES ?cls { wd:Q19723451 wd:Q22645 }
                  ?item wdt:P31 ?cls .
                  OPTIONAL { ?item wdt:P176 ?brand . }
                  OPTIONAL { ?item wdt:P178 ?dev . }
                  OPTIONAL { ?item wdt:P306 ?os . }
                  OPTIONAL { ?item wdt:P880 ?cpu . }
                  OPTIONAL { ?item wdt:P2067 ?mass . }
                  OPTIONAL { ?item wdt:P2928 ?ram . }
                  OPTIONAL { ?item wdt:P577 ?inception . }
                  OPTIONAL { ?item wdt:P18 ?image . }
                  %s
                  SERVICE wikibase:label { bd:serviceParam wikibase:language "en". }
                }
                ORDER BY DESC(?inception)
                LIMIT %d
                OFFSET %d
                """.formatted(filterClause, safeLimit, safeOffset);

        try {
            String url = sparqlEndpoint + "?format=json&query=" + URLEncoder.encode(sparql, StandardCharsets.UTF_8);
            String body = restClient.get()
                    .uri(URI.create(url))
                    .header("User-Agent", "CompareHub/1.0 (https://github.com/comparehub; smartphone-catalogue)")
                    .header("Accept", "application/sparql-results+json")
                    .retrieve()
                    .body(String.class);

            if (body == null || body.isBlank()) {
                return List.of();
            }

            JsonNode root = objectMapper.readTree(body);
            JsonNode bindings = root.path("results").path("bindings");
            if (!bindings.isArray()) {
                return List.of();
            }

            Map<String, SmartphoneCatalogueEntryDto> dedup = new LinkedHashMap<>();
            for (JsonNode row : bindings) {
                String itemUri = row.path("item").path("value").asText("");
                String qId = extractQId(itemUri);
                String label = row.path("itemLabel").path("value").asText("").trim();
                if (qId.isBlank() || label.isBlank() || label.equals(qId) || label.matches("^Q\\d+$")) {
                    continue;
                }

                String brand = resolveBrand(
                        cleanLabel(textOrNull(row, "brandLabel")),
                        cleanLabel(textOrNull(row, "devLabel")),
                        label);

                String os = cleanLabel(textOrNull(row, "osLabel"));
                String cpu = cleanLabel(textOrNull(row, "cpuLabel"));
                Integer weightGrams = parseWeightGrams(textOrNull(row, "mass"));
                String ramRaw = cleanLabel(textOrNull(row, "ramLabel"));
                String ramNorm = attributeExtractor != null && ramRaw != null ? attributeExtractor.normalizeRam(ramRaw) : null;
                Integer ramGb = parseIntGb(ramNorm);

                LocalDate launchDate = parseLocalDate(textOrNull(row, "inception"));
                Integer launchYear = launchDate != null ? Integer.valueOf(launchDate.getYear()) : parseYear(textOrNull(row, "inception"));
                String imageUrl = textOrNull(row, "image");

                SmartphoneCatalogueEntryDto entry = SmartphoneCatalogueEntryDto.builder()
                        .name(label)
                        .brand(brand)
                        .model(label)
                        .imageUrl(imageUrl)
                        .operatingSystem(os)
                        .processor(cpu)
                        .ram(ramNorm)
                        .ramGb(ramGb)
                        .weightGrams(weightGrams)
                        .launchDate(launchDate)
                        .launchYear(launchYear)
                        .productSource(getSourceName())
                        .sourceProductId(qId)
                        .verificationStatus("SOURCE_ATTRIBUTED")
                        .build();

                dedup.putIfAbsent(qId, entry);
            }
            return new ArrayList<>(dedup.values());
        } catch (Exception e) {
            log.warn("Wikidata smartphone catalogue fetch failed: {}", e.getMessage());
            return List.of();
        }
    }

    private String resolveBrand(String rawManufacturer, String rawDeveloper, String label) {
        // Prefer developer (e.g. Google for Pixel, Apple for iPhone) if manufacturer is a contract assembler
        String candidate = null;
        if (rawDeveloper != null && !isContractManufacturer(rawDeveloper)) {
            candidate = rawDeveloper;
        } else if (rawManufacturer != null && !isContractManufacturer(rawManufacturer)) {
            candidate = rawManufacturer;
        }
        if (candidate == null && attributeExtractor != null && label != null) {
            for (String token : label.split("\\s+")) {
                String normalized = attributeExtractor.normalizeBrand(token);
                if (!"Generic".equalsIgnoreCase(normalized)) {
                    return normalized;
                }
            }
        }
        return candidate;
    }

    private boolean isContractManufacturer(String val) {
        String lower = val.toLowerCase(Locale.ROOT);
        for (String cm : CONTRACT_MANUFACTURERS) {
            if (lower.contains(cm)) return true;
        }
        return false;
    }

    private String buildFilterClause(String query) {
        if (query == null || query.isBlank()) {
            return "?item rdfs:label ?l . FILTER(LANG(?l) = \"en\")";
        }
        String sanitized = query.replace("\"", "").replace("\\", "").trim();
        if (sanitized.isBlank()) {
            return "?item rdfs:label ?l . FILTER(LANG(?l) = \"en\")";
        }
        return "?item rdfs:label ?l . FILTER(LANG(?l) = \"en\" && CONTAINS(LCASE(?l), LCASE(\"" + sanitized + "\")))";
    }

    private String extractQId(String uri) {
        int idx = uri.lastIndexOf('/');
        return idx >= 0 ? uri.substring(idx + 1) : uri;
    }

    private String textOrNull(JsonNode row, String field) {
        JsonNode node = row.get(field);
        if (node == null || node.isMissingNode()) return null;
        String val = node.path("value").asText("").trim();
        return val.isEmpty() ? null : val;
    }

    private String cleanLabel(String val) {
        if (val == null) return null;
        if (val.matches("^Q\\d+$")) return null;
        return val;
    }

    private Integer parseWeightGrams(String raw) {
        if (raw == null) return null;
        Matcher m = NUMBER_PATTERN.matcher(raw);
        if (!m.find()) return null;
        try {
            double val = Double.parseDouble(m.group(1));
            if (val > 0 && val < 2) {
                return (int) Math.round(val * 1000);
            }
            if (val >= 50 && val <= 1000) {
                return (int) Math.round(val);
            }
        } catch (NumberFormatException ignored) {
        }
        return null;
    }

    private Integer parseIntGb(String ramNorm) {
        if (ramNorm == null) return null;
        Matcher m = NUMBER_PATTERN.matcher(ramNorm);
        if (m.find()) {
            try {
                return (int) Math.round(Double.parseDouble(m.group(1)));
            } catch (NumberFormatException ignored) {
            }
        }
        return null;
    }

    private LocalDate parseLocalDate(String raw) {
        if (raw == null || raw.length() < 10) return null;
        try {
            return LocalDate.parse(raw.substring(0, 10));
        } catch (Exception ignored) {
            return null;
        }
    }

    private Integer parseYear(String raw) {
        if (raw == null) return null;
        Matcher m = YEAR_PATTERN.matcher(raw);
        return m.find() ? Integer.parseInt(m.group(1)) : null;
    }
}
