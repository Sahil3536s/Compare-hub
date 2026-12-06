package com.comparehub.controller;

import com.comparehub.dto.SmartphoneComparisonDto;
import com.comparehub.dto.SmartphoneFacetsDto;
import com.comparehub.dto.SmartphoneProductDto;
import com.comparehub.dto.SmartphoneSearchResponseDto;
import com.comparehub.security.CustomUserDetailsService;
import com.comparehub.security.JwtAuthenticationEntryPoint;
import com.comparehub.security.JwtTokenProvider;
import com.comparehub.service.SmartphoneCatalogueService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(SmartphoneController.class)
@AutoConfigureMockMvc(addFilters = false)
class SmartphoneControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private SmartphoneCatalogueService smartphoneCatalogueService;

    @MockBean
    private JwtTokenProvider jwtTokenProvider;

    @MockBean
    private CustomUserDetailsService customUserDetailsService;

    @MockBean
    private JwtAuthenticationEntryPoint jwtAuthenticationEntryPoint;

    @Test
    void testSearchSmartphonesReturnsOk() throws Exception {
        SmartphoneProductDto phone = SmartphoneProductDto.builder()
                .id(1L)
                .name("Samsung Galaxy S25 Ultra (12GB, 256GB)")
                .brand("Samsung")
                .category("Smartphones")
                .catalogueOnly(false)
                .lowestVerifiedPrice(new BigDecimal("129999"))
                .verifiedOfferCount(1)
                .build();

        SmartphoneSearchResponseDto resp = SmartphoneSearchResponseDto.builder()
                .query("galaxy")
                .page(1)
                .pageSize(20)
                .totalItems(1)
                .totalPages(1)
                .items(List.of(phone))
                .facets(SmartphoneFacetsDto.builder().build())
                .build();

        when(smartphoneCatalogueService.searchSmartphones(
                any(), any(), any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(),
                any(), anyInt(), anyInt()))
                .thenReturn(resp);

        mockMvc.perform(get("/api/smartphones").param("q", "galaxy"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].brand").value("Samsung"));
    }

    @Test
    void testInvalidFiltersReturnBadRequest() throws Exception {
        mockMvc.perform(get("/api/smartphones").param("minPrice", "-100"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/smartphones").param("minPrice", "50000").param("maxPrice", "10000"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/smartphones").param("page", "0"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void testCompareSmartphonesEndpoint() throws Exception {
        when(smartphoneCatalogueService.compareSmartphones(List.of(1L, 2L)))
                .thenReturn(SmartphoneComparisonDto.builder()
                        .hasDifferences(true)
                        .summary("Comparing 2 smartphone(s).")
                        .build());

        mockMvc.perform(get("/api/smartphones/compare").param("ids", "1,2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasDifferences").value(true));
    }

    @Test
    void testRecommendationsAndSourcesEndpoints() throws Exception {
        when(smartphoneCatalogueService.recommendSmartphones(any(), any(), any(), any(), any(), any(), any(), any(), any(), anyInt()))
                .thenReturn(List.of());
        when(smartphoneCatalogueService.getCatalogueSourceStatuses())
                .thenReturn(List.of(Map.of("source", "WIKIDATA", "configured", true)));

        mockMvc.perform(get("/api/smartphones/recommendations").param("maxBudget", "50000"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/smartphones/sources"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].source").value("WIKIDATA"));
    }

    @Test
    void testSyncCatalogueEndpoint() throws Exception {
        when(smartphoneCatalogueService.syncFromExternalSources("pixel", 10))
                .thenReturn(Map.of("fetched", 2, "imported", 2));

        mockMvc.perform(post("/api/smartphones/catalogue/sync").param("q", "pixel").param("limit", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.imported").value(2));
    }
}
