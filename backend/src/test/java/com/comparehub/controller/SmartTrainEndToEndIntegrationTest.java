package com.comparehub.controller;

import com.comparehub.model.RailwayDataSourceType;
import com.comparehub.provider.TrainDataProvider;
import com.comparehub.provider.impl.BenchmarkRailwayData;
import com.comparehub.provider.impl.BenchmarkTrainDataProvider;
import com.comparehub.security.CustomUserDetailsService;
import com.comparehub.security.JwtAuthenticationEntryPoint;
import com.comparehub.security.JwtTokenProvider;
import com.comparehub.service.TrainSearchService;
import com.comparehub.service.impl.TrainSearchServiceImpl;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end integration verification for the Smart Train module.
 * Wires the real REST controller, real TrainSearchServiceImpl, and real BenchmarkTrainDataProvider
 * without mocking, executing complete end-to-end requests through the Spring MVC application context.
 */
@WebMvcTest(controllers = TrainSearchController.class)
@Import({TrainSearchServiceImpl.class, BenchmarkTrainDataProvider.class})
@AutoConfigureMockMvc(addFilters = false)
class SmartTrainEndToEndIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ApplicationContext applicationContext;

    @Autowired
    private TrainSearchController trainSearchController;

    @Autowired
    private TrainSearchService trainSearchService;

    @Autowired
    private TrainDataProvider trainDataProvider;

    @MockBean
    private JwtTokenProvider jwtTokenProvider;

    @MockBean
    private CustomUserDetailsService customUserDetailsService;

    @MockBean
    private JwtAuthenticationEntryPoint jwtAuthenticationEntryPoint;

    @Test
    @DisplayName("0. Verify Spring Boot discovers and cleanly injects all Smart Train components without ambiguity")
    void verifySpringContextDiscoveryAndBeanInjection() {
        assertNotNull(trainSearchController, "TrainSearchController must be discoverable in context");
        assertNotNull(trainSearchService, "TrainSearchService must be discoverable and injected");
        assertTrue(trainSearchService instanceof TrainSearchServiceImpl, "Should be TrainSearchServiceImpl instance");
        assertNotNull(trainDataProvider, "TrainDataProvider must be discoverable and injected");
        assertTrue(trainDataProvider instanceof BenchmarkTrainDataProvider, "Should be BenchmarkTrainDataProvider instance");

        Map<String, TrainDataProvider> providers = applicationContext.getBeansOfType(TrainDataProvider.class);
        assertEquals(1, providers.size(), "Exactly 1 TrainDataProvider bean must exist, avoiding ambiguous injection");
    }

    @Test
    @DisplayName("1. Station autocomplete returns real benchmark stations")
    void scenario1_StationAutocomplete_ReturnsBenchmarkStations() throws Exception {
        mockMvc.perform(get("/api/trains/stations")
                        .param("q", "Delhi")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(greaterThanOrEqualTo(1))))
                .andExpect(jsonPath("$[0].code").value("NDLS"))
                .andExpect(jsonPath("$[0].name").value("New Delhi"))
                .andExpect(jsonPath("$[0].cityName").value("Delhi"))
                .andExpect(jsonPath("$[0].zone").value("NR"));
    }

    @Test
    @DisplayName("2. A valid station pair returns real matching trains from benchmark dataset")
    void scenario2_ValidStationPair_ReturnsMatchingTrains() throws Exception {
        mockMvc.perform(get("/api/trains/search")
                        .param("from", "NDLS")
                        .param("to", "MMCT")
                        .param("date", "2026-11-30")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fromStation.code").value("NDLS"))
                .andExpect(jsonPath("$.toStation.code").value("MMCT"))
                .andExpect(jsonPath("$.totalTrainsFound").value(2))
                .andExpect(jsonPath("$.fastestDurationMinutes").value(940))
                .andExpect(jsonPath("$.cheapestPrice").value(1920.00))
                .andExpect(jsonPath("$.cheapestClass").value("3E"))
                .andExpect(jsonPath("$.trains", hasSize(2)))
                .andExpect(jsonPath("$.trains[0].classes", hasSize(greaterThan(0))));
    }

    @Test
    @DisplayName("3. Train search filters by travel class and train type")
    void scenario3_TrainSearch_FiltersByClassAndTrainType() throws Exception {
        // Filter by 3E (Third AC Economy) which is only on August Kranti (12954)
        mockMvc.perform(get("/api/trains/search")
                        .param("from", "NDLS")
                        .param("to", "MMCT")
                        .param("date", "2026-11-30")
                        .param("travelClass", "3E")
                        .param("trainType", "RAJDHANI")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalTrainsFound").value(1))
                .andExpect(jsonPath("$.trains[0].trainNumber").value("12954"))
                .andExpect(jsonPath("$.trains[0].trainType").value("Rajdhani Express"))
                .andExpect(jsonPath("$.cheapestPrice").value(1920.00))
                .andExpect(jsonPath("$.cheapestClass").value("3E"));
    }

    @Test
    @DisplayName("4. Search sorting and maximum fare/duration filters work end-to-end")
    void scenario4_SearchSortingAndMaxFareDurationFilters() throws Exception {
        // Filter maxDuration <= 950min and maxPrice <= 2500 -> Only 12952 (940min, 2090.00) matches
        mockMvc.perform(get("/api/trains/search")
                        .param("from", "NDLS")
                        .param("to", "MMCT")
                        .param("date", "2026-11-30")
                        .param("sortBy", "duration")
                        .param("maxDurationMinutes", "950")
                        .param("maxPrice", "2500.00")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalTrainsFound").value(1))
                .andExpect(jsonPath("$.trains[0].trainNumber").value("12952"))
                .andExpect(jsonPath("$.trains[0].fastest").value(true));
    }

    @Test
    @DisplayName("5. An unsupported route returns an empty result with helpful suggestions")
    void scenario5_UnsupportedRoute_ReturnsEmptyResult() throws Exception {
        mockMvc.perform(get("/api/trains/search")
                        .param("from", "PNBE")
                        .param("to", "SBC")
                        .param("date", "2026-11-30")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalTrainsFound").value(0))
                .andExpect(jsonPath("$.trains", hasSize(0)))
                .andExpect(jsonPath("$.alternativeSuggestions", hasSize(greaterThan(0))))
                .andExpect(jsonPath("$.dataSource.sourceType").value("SCHEDULE_BENCHMARK"));
    }

    @Test
    @DisplayName("6. A valid train number returns detailed schedule information with stops")
    void scenario6_ValidTrainNumber_ReturnsDetailedSchedule() throws Exception {
        mockMvc.perform(get("/api/trains/12952")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trainNumber").value("12952"))
                .andExpect(jsonPath("$.trainName").value("New Delhi - Mumbai Central Tejas Rajdhani Express"))
                .andExpect(jsonPath("$.pantryCarAvailable").value(true))
                .andExpect(jsonPath("$.cateringAvailable").value(true))
                .andExpect(jsonPath("$.stops", hasSize(4)))
                .andExpect(jsonPath("$.stops[0].stationCode").value("NDLS"))
                .andExpect(jsonPath("$.stops[1].stationCode").value("KOTA"))
                .andExpect(jsonPath("$.stops[2].stationCode").value("BRC"))
                .andExpect(jsonPath("$.stops[3].stationCode").value("MMCT"))
                .andExpect(jsonPath("$.dataSource.sourceType").value("SCHEDULE_BENCHMARK"));
    }

    @Test
    @DisplayName("7. An unknown train number returns HTTP 404")
    void scenario7_UnknownTrainNumber_ReturnsHttp404() throws Exception {
        mockMvc.perform(get("/api/trains/99999")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Not Found"))
                .andExpect(jsonPath("$.message").value(containsString("Train not found with number: 99999")));
    }

    @Test
    @DisplayName("8. Invalid parameters return HTTP 400")
    void scenario8_InvalidParameters_ReturnsHttp400() throws Exception {
        // Same origin and destination
        mockMvc.perform(get("/api/trains/search")
                        .param("from", "NDLS")
                        .param("to", "NDLS")
                        .param("date", "2026-11-30")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value(containsString("identical")));

        // Malformed date
        mockMvc.perform(get("/api/trains/search")
                        .param("from", "NDLS")
                        .param("to", "MMCT")
                        .param("date", "2026/11/30")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("Invalid journey date format")));

        // Missing date
        mockMvc.perform(get("/api/trains/search")
                        .param("from", "NDLS")
                        .param("to", "MMCT")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("Journey date ('date') is required")));
    }

    @Test
    @DisplayName("9. Every benchmark response preserves source metadata and disclaimer")
    void scenario9_EveryBenchmarkResponse_PreservesProvenanceAndDisclaimer() throws Exception {
        // In search endpoint
        mockMvc.perform(get("/api/trains/search")
                        .param("from", "NDLS")
                        .param("to", "MMCT")
                        .param("date", "2026-11-30")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dataSource.sourceType").value("SCHEDULE_BENCHMARK"))
                .andExpect(jsonPath("$.dataSource.providerName").value("CompareHub Railway Schedule Benchmark Engine"))
                .andExpect(jsonPath("$.dataSource.liveData").value(false))
                .andExpect(jsonPath("$.dataSource.disclaimer").value(containsString("illustrative estimates")))
                .andExpect(jsonPath("$.dataSource.disclaimer").value(containsString("NOT live railway or IRCTC data")));

        // In train details endpoint
        mockMvc.perform(get("/api/trains/12952")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dataSource.sourceType").value("SCHEDULE_BENCHMARK"))
                .andExpect(jsonPath("$.dataSource.liveData").value(false))
                .andExpect(jsonPath("$.dataSource.disclaimer").value(containsString("SCHEDULE_ESTIMATE")));
    }

    @Test
    @DisplayName("10. No benchmark response claims live availability or booking confirmation")
    void scenario10_NoBenchmarkResponse_ClaimsLiveAvailabilityOrConfirmation() throws Exception {
        mockMvc.perform(get("/api/trains/search")
                        .param("from", "NDLS")
                        .param("to", "MMCT")
                        .param("date", "2026-11-30")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                // Ensure all classes in the result have availabilityStatus = SCHEDULE_ESTIMATE
                .andExpect(jsonPath("$.trains[*].classes[*].availabilityStatus", everyItem(is(BenchmarkRailwayData.SCHEDULE_ESTIMATE_STATUS))))
                .andExpect(jsonPath("$.trains[*].classes[*].availabilityStatus", not(hasItem("AVAILABLE_CONFIRMED"))))
                .andExpect(jsonPath("$.trains[*].classes[*].availabilityStatus", not(hasItem("CONFIRMED"))));
    }
}
