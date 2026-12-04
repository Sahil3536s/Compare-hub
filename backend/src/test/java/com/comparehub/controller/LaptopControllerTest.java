package com.comparehub.controller;

import com.comparehub.dto.LaptopComparisonDto;
import com.comparehub.dto.LaptopFacetsDto;
import com.comparehub.dto.LaptopProductDto;
import com.comparehub.dto.LaptopSearchResponseDto;
import com.comparehub.security.CustomUserDetailsService;
import com.comparehub.security.JwtAuthenticationEntryPoint;
import com.comparehub.security.JwtTokenProvider;
import com.comparehub.service.LaptopCatalogueService;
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

@WebMvcTest(LaptopController.class)
@AutoConfigureMockMvc(addFilters = false)
class LaptopControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private LaptopCatalogueService laptopCatalogueService;

    @MockBean
    private JwtTokenProvider jwtTokenProvider;

    @MockBean
    private CustomUserDetailsService customUserDetailsService;

    @MockBean
    private JwtAuthenticationEntryPoint jwtAuthenticationEntryPoint;

    @Test
    void testSearchLaptopsReturnsOk() throws Exception {
        LaptopProductDto laptop = LaptopProductDto.builder()
                .id(9L)
                .name("Apple Macbook Air (16GB RAM, 512GB, Starlight)")
                .brand("Apple")
                .category("Laptops")
                .catalogueOnly(false)
                .lowestVerifiedPrice(new BigDecimal("144900"))
                .verifiedOfferCount(1)
                .build();

        LaptopSearchResponseDto resp = LaptopSearchResponseDto.builder()
                .query("macbook")
                .page(1).pageSize(20).totalItems(1).totalPages(1)
                .items(List.of(laptop))
                .facets(LaptopFacetsDto.builder().build())
                .build();

        when(laptopCatalogueService.searchLaptops(
                any(), any(), any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any(), any(),
                any(), anyInt(), anyInt()))
                .thenReturn(resp);

        mockMvc.perform(get("/api/laptops").param("q", "macbook"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].brand").value("Apple"));
    }

    @Test
    void testInvalidFiltersReturnBadRequest() throws Exception {
        mockMvc.perform(get("/api/laptops").param("minPrice", "-10"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/laptops").param("minPrice", "80000").param("maxPrice", "40000"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/laptops").param("page", "0"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void testGetDetailCompareRecommendationsAndSources() throws Exception {
        when(laptopCatalogueService.getLaptopById(9L))
                .thenReturn(LaptopProductDto.builder().id(9L).name("MacBook Air").brand("Apple").build());
        when(laptopCatalogueService.compareLaptops(List.of(9L, 45L)))
                .thenReturn(LaptopComparisonDto.builder().hasDifferences(true).summary("Comparing 2 laptop(s).").build());
        when(laptopCatalogueService.recommendLaptops(any(), any(), any(), any(), any(), any(), any(), any(), anyInt()))
                .thenReturn(List.of());
        when(laptopCatalogueService.getCatalogueSourceStatuses())
                .thenReturn(List.of(Map.of("source", "WIKIDATA", "configured", true)));

        mockMvc.perform(get("/api/laptops/9")).andExpect(status().isOk());
        mockMvc.perform(get("/api/laptops/compare").param("ids", "9,45"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasDifferences").value(true));
        mockMvc.perform(get("/api/laptops/recommendations").param("maxBudget", "150000"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/laptops/sources"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].source").value("WIKIDATA"));
    }

    @Test
    void testSyncCatalogueEndpoint() throws Exception {
        when(laptopCatalogueService.syncFromExternalSources("thinkpad", 10))
                .thenReturn(Map.of("fetchedCount", 3, "insertedCount", 3));

        mockMvc.perform(post("/api/laptops/catalogue/sync").param("q", "thinkpad").param("limit", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.insertedCount").value(3));
    }
}
