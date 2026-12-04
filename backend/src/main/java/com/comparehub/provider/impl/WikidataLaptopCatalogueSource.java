package com.comparehub.provider.impl;

import com.comparehub.dto.LaptopCatalogueEntryDto;
import com.comparehub.provider.LaptopCatalogueSource;
import com.comparehub.service.ProductAttributeExtractor;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Legitimate open-data laptop catalogue adapter using Wikidata SPARQL (CC0 1.0 Public Domain).
 * Endpoint: https://query.wikidata.org/sparql
 * Authentication: None required (polite User-Agent header per Wikimedia policy).
 */
@Slf4j
@Component
public class WikidataLaptopCatalogueSource implements LaptopCatalogueSource {

    private static final Pattern YEAR_PATTERN = Pattern.compile("\\b(199[0-9]|20[0-2][0-9])\\b");
    private static final Pattern NUMBER_PATTERN = Pattern.compile("(\\d+(?:\\.\\d+)?)");
    private static final Pattern SCREEN_SIZE_PATTERN = Pattern.compile("\\b(1[1-8](?:\\.[0-9])?)\\s*(?:-?inch|inches|\")\\b", Pattern.CASE_INSENSITIVE);
    private static final Set<String> CONTRACT_MANUFACTURERS = Set.of(
            "foxconn", "pegatron", "wistron", "quanta", "compal", "inventec", "luxshare"
    );

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final ProductAttributeExtractor attributeExtractor;

    @Value("${app.catalogue.wikidata.enabled:true}")
    private boolean enabled = true;

    @Value("${app.catalogue.wikidata.endpoint:https://query.wikidata.org/sparql}")
    private String sparqlEndpoint = "https://query.wikidata.org/sparql";

    @Autowired
    public WikidataLaptopCatalogueSource(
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
    public List<LaptopCatalogueEntryDto> fetchLaptops(String query, int limit) {
        return fetchLaptops(query, limit, 0);
    }

    @Override
    public List<LaptopCatalogueEntryDto> fetchLaptops(String query, int limit, int offset) {
        if (!isConfigured()) {
            return List.of();
        }
        int safeLimit = Math.max(1, Math.min(limit, 50));
        int safeOffset = Math.max(0, offset);
        String filterClause = buildFilterClause(query);

        String sparql = """
                SELECT DISTINCT ?item ?itemLabel ?brandLabel ?devLabel ?osLabel ?cpuLabel ?mass ?inception ?image WHERE {
                  VALUES ?cls { wd:Q3962 wd:Q211002 }
                  ?item wdt:P31 ?cls .
                  OPTIONAL { ?item wdt:P176 ?brand . }
                  OPTIONAL { ?item wdt:P178 ?dev . }
                  OPTIONAL { ?item wdt:P306 ?os . }
                  OPTIONAL { ?item wdt:P880 ?cpu . }
                  OPTIONAL { ?item wdt:P2067 ?mass . }
                  OPTIONAL { ?item wdt:P577 ?inception . }
                  OPTIONAL { ?item wdt:P18 ?image . }
                  %s
                  SERVICE wikibase:label { bd:serviceParam wikibase:language "en". }
                }
                LIMIT %d
                OFFSET %d
                """.formatted(filterClause, safeLimit, safeOffset);

        try {
            String url = sparqlEndpoint + "?format=json&query=" + URLEncoder.encode(sparql, StandardCharsets.UTF_8);
            String body = restClient.get()
                    .uri(URI.create(url))
                    .header("User-Agent", "CompareHub/1.0 (https://github.com/comparehub; laptop-catalogue)")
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

            Instant now = Instant.now();
            Map<String, LaptopCatalogueEntryDto> dedup = new LinkedHashMap<>();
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
                String procMfg = resolveProcessorManufacturer(cpu);
                BigDecimal weightKg = parseWeightKg(textOrNull(row, "mass"));
                Integer launchYear = parseLaunchYear(textOrNull(row, "inception"));
                BigDecimal screenSize = parseScreenSize(label);
                String imageUrl = textOrNull(row, "image");

                LaptopCatalogueEntryDto entry = LaptopCatalogueEntryDto.builder()
                        .name(label)
                        .brand(brand)
                        .model(label)
                        .imageUrl(imageUrl)
                        .operatingSystem(os)
                        .processorManufacturer(procMfg)
                        .processorModel(cpu)
                        .screenSizeInches(screenSize)
                        .weightKg(weightKg)
                        .launchYear(launchYear)
                        .productType(label.toLowerCase(Locale.ROOT).contains("2-in-1") || label.toLowerCase(Locale.ROOT).contains("yoga")
                                ? "2-in-1 Convertible" : "Laptop")
                        .productSource(getSourceName())
                        .sourceProductId(qId)
                        .sourceUrl("https://www.wikidata.org/wiki/" + qId)
                        .verificationStatus("SOURCE_ATTRIBUTED")
                        .lastVerifiedAt(now)
                        .build();

                dedup.putIfAbsent(qId, entry);
            }
            return new ArrayList<>(dedup.values());
        } catch (Exception e) {
            log.warn("Wikidata laptop catalogue fetch failed: {}", e.getMessage());
            return List.of();
        }
    }

    private String resolveBrand(String rawManufacturer, String rawDeveloper, String label) {
        String candidate = null;
        if (rawDeveloper != null && !isContractManufacturer(rawDeveloper)) {
            candidate = rawDeveloper;
        } else if (rawManufacturer != null && !isContractManufacturer(rawManufacturer)) {
            candidate = rawManufacturer;
        }
        if (candidate == null && label != null) {
            String lower = label.toLowerCase(Locale.ROOT);
            if (lower.contains("macbook")) return "Apple";
            if (lower.contains("thinkpad") || lower.contains("ideapad") || lower.contains("yoga")) return "Lenovo";
            if (lower.contains("zenbook") || lower.contains("vivobook") || lower.contains("rog")) return "Asus";
            if (lower.contains("xps") || lower.contains("inspiron") || lower.contains("latitude") || lower.contains("alienware")) return "Dell";
            if (lower.contains("pavilion") || lower.contains("spectre") || lower.contains("envy") || lower.contains("elitebook") || lower.contains("omen")) return "HP";
            if (lower.contains("surface")) return "Microsoft";
            if (lower.contains("aspire") || lower.contains("predator") || lower.contains("swift")) return "Acer";
            if (lower.contains("gram")) return "LG";
            if (attributeExtractor != null) {
                for (String token : label.split("\\s+")) {
                    String normalized = attributeExtractor.normalizeBrand(token);
                    if (!"Generic".equalsIgnoreCase(normalized)) {
                        return normalized;
                    }
                }
            }
        }
        return candidate;
    }

    private String resolveProcessorManufacturer(String cpu) {
        if (cpu == null) return null;
        String lower = cpu.toLowerCase(Locale.ROOT);
        if (lower.contains("intel") || lower.contains("core i") || lower.contains("core ultra") || lower.contains("celeron") || lower.contains("pentium") || lower.contains("xeon")) {
            return "Intel";
        }
        if (lower.contains("amd") || lower.contains("ryzen") || lower.contains("athlon")) {
            return "AMD";
        }
        if (lower.contains("apple") || lower.matches(".*\\bm[1-5](?:\\s+(?:pro|max|ultra))?\\b.*")) {
            return "Apple";
        }
        if (lower.contains("qualcomm") || lower.contains("snapdragon")) {
            return "Qualcomm";
        }
        return null;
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
        if (val == null || val.matches("^Q\\d+$")) return null;
        return val;
    }

    private BigDecimal parseWeightKg(String raw) {
        if (raw == null) return null;
        Matcher m = NUMBER_PATTERN.matcher(raw);
        if (!m.find()) return null;
        try {
            double val = Double.parseDouble(m.group(1));
            if (val > 0.4 && val < 6.0) {
                return BigDecimal.valueOf(val).setScale(2, RoundingMode.HALF_UP);
            }
            if (val >= 400 && val <= 6000) {
                return BigDecimal.valueOf(val / 1000.0).setScale(2, RoundingMode.HALF_UP);
            }
        } catch (NumberFormatException ignored) {
        }
        return null;
    }

    private Integer parseLaunchYear(String raw) {
        if (raw == null) return null;
        if (raw.length() >= 10) {
            try {
                return Integer.valueOf(LocalDate.parse(raw.substring(0, 10)).getYear());
            } catch (Exception ignored) {
            }
        }
        Matcher m = YEAR_PATTERN.matcher(raw);
        return m.find() ? Integer.valueOf(m.group(1)) : null;
    }

    private BigDecimal parseScreenSize(String label) {
        if (label == null) return null;
        Matcher m = SCREEN_SIZE_PATTERN.matcher(label);
        if (m.find()) {
            try {
                return new BigDecimal(m.group(1));
            } catch (NumberFormatException ignored) {
            }
        }
        return null;
    }
}
