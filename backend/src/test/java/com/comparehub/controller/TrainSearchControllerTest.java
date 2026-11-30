package com.comparehub.controller;

import com.comparehub.dto.DataSourceDto;
import com.comparehub.dto.TrainClassFareDto;
import com.comparehub.dto.TrainDetailsDto;
import com.comparehub.dto.TrainScheduleStopDto;
import com.comparehub.dto.TrainSearchRequestDto;
import com.comparehub.dto.TrainSearchResponseDto;
import com.comparehub.dto.TrainSearchResultDto;
import com.comparehub.dto.TrainStationDto;
import com.comparehub.model.RailwayClass;
import com.comparehub.model.RailwayDataSourceType;
import com.comparehub.model.TrainType;
import com.comparehub.security.CustomUserDetailsService;
import com.comparehub.security.JwtAuthenticationEntryPoint;
import com.comparehub.security.JwtTokenProvider;
import com.comparehub.service.TrainSearchService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(TrainSearchController.class)
@AutoConfigureMockMvc(addFilters = false)
class TrainSearchControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private TrainSearchService trainSearchService;

    @MockBean
    private JwtTokenProvider jwtTokenProvider;

    @MockBean
    private CustomUserDetailsService customUserDetailsService;

    @MockBean
    private JwtAuthenticationEntryPoint jwtAuthenticationEntryPoint;

    @Test
    @DisplayName("GET /api/trains/stations returns station suggestions")
    void suggestStations_WithQuery_Returns200AndStations() throws Exception {
        TrainStationDto ndls = TrainStationDto.builder()
                .code("NDLS")
                .name("New Delhi")
                .cityName("Delhi")
                .displayName("New Delhi (NDLS)")
                .build();

        when(trainSearchService.suggestStations("del")).thenReturn(List.of(ndls));

        mockMvc.perform(get("/api/trains/stations")
                        .param("q", "del")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("NDLS"))
                .andExpect(jsonPath("$[0].name").value("New Delhi"));
    }

    @Test
    @DisplayName("GET /api/trains/stations with blank query returns default station hubs")
    void suggestStations_BlankQuery_Returns200() throws Exception {
        when(trainSearchService.suggestStations("")).thenReturn(Collections.emptyList());

        mockMvc.perform(get("/api/trains/stations")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("GET /api/trains/search with valid params returns 200 and search response")
    void searchTrains_ValidParams_Returns200AndResponse() throws Exception {
        LocalDate date = LocalDate.of(2026, 11, 30);

        DataSourceDto ds = DataSourceDto.builder()
                .sourceType(RailwayDataSourceType.SCHEDULE_BENCHMARK)
                .providerName("CompareHub Railway Schedule Benchmark Engine")
                .retrievedAt(Instant.now())
                .isLiveData(false)
                .disclaimer("Schedules and fares are illustrative estimates.")
                .build();

        TrainStationDto origin = TrainStationDto.builder().code("NDLS").name("New Delhi").build();
        TrainStationDto dest = TrainStationDto.builder().code("MMCT").name("Mumbai Central").build();

        TrainSearchResultDto resultTrain = TrainSearchResultDto.builder()
                .trainNumber("12952")
                .trainName("Tejas Rajdhani Express")
                .trainType(TrainType.RAJDHANI)
                .originStation(origin)
                .destinationStation(dest)
                .departureTime(LocalTime.of(16, 55))
                .arrivalTime(LocalTime.of(8, 35))
                .durationMinutes(940)
                .formattedDuration("15h 40m")
                .cheapestFare(new BigDecimal("2090.00"))
                .cheapestClass("3A")
                .isFastest(true)
                .isCheapest(true)
                .classes(List.of(
                        TrainClassFareDto.builder()
                                .railwayClass(RailwayClass.THIRD_AC)
                                .classCode("3A")
                                .baseFare(new BigDecimal("2090.00"))
                                .availabilityStatus("SCHEDULE_ESTIMATE")
                                .build()
                ))
                .build();

        TrainSearchResponseDto mockResponse = TrainSearchResponseDto.builder()
                .fromStation(origin)
                .toStation(dest)
                .journeyDate(date)
                .totalTrainsFound(1)
                .cheapestPrice(new BigDecimal("2090.00"))
                .cheapestClass("3A")
                .fastestDurationMinutes(940)
                .trains(List.of(resultTrain))
                .alternativeSuggestions(Collections.emptyList())
                .dataSource(ds)
                .build();

        when(trainSearchService.searchTrains(any(TrainSearchRequestDto.class))).thenReturn(mockResponse);

        mockMvc.perform(get("/api/trains/search")
                        .param("from", "NDLS")
                        .param("to", "MMCT")
                        .param("date", "2026-11-30")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fromStation.code").value("NDLS"))
                .andExpect(jsonPath("$.toStation.code").value("MMCT"))
                .andExpect(jsonPath("$.totalTrainsFound").value(1))
                .andExpect(jsonPath("$.cheapestPrice").value(2090.00))
                .andExpect(jsonPath("$.cheapestClass").value("3A"))
                .andExpect(jsonPath("$.trains[0].trainNumber").value("12952"))
                .andExpect(jsonPath("$.trains[0].fastest").value(true))
                .andExpect(jsonPath("$.dataSource.sourceType").value("SCHEDULE_BENCHMARK"))
                .andExpect(jsonPath("$.dataSource.liveData").value(false))
                .andExpect(jsonPath("$.dataSource.disclaimer").isNotEmpty());
    }

    @Test
    @DisplayName("GET /api/trains/search missing required params returns 400 Bad Request")
    void searchTrains_MissingRequiredParams_Returns400() throws Exception {
        // Missing 'from'
        mockMvc.perform(get("/api/trains/search")
                        .param("to", "MMCT")
                        .param("date", "2026-11-30")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Bad Request"));

        // Missing 'to'
        mockMvc.perform(get("/api/trains/search")
                        .param("from", "NDLS")
                        .param("date", "2026-11-30")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Bad Request"));

        // Missing 'date'
        mockMvc.perform(get("/api/trains/search")
                        .param("from", "NDLS")
                        .param("to", "MMCT")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Bad Request"));
    }

    @Test
    @DisplayName("GET /api/trains/search with malformed date format returns 400 Bad Request")
    void searchTrains_MalformedDate_Returns400() throws Exception {
        mockMvc.perform(get("/api/trains/search")
                        .param("from", "NDLS")
                        .param("to", "MMCT")
                        .param("date", "30-11-2026")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Invalid journey date format")));
    }

    @Test
    @DisplayName("GET /api/trains/search with invalid travelClass returns 400 Bad Request")
    void searchTrains_InvalidTravelClass_Returns400() throws Exception {
        mockMvc.perform(get("/api/trains/search")
                        .param("from", "NDLS")
                        .param("to", "MMCT")
                        .param("date", "2026-11-30")
                        .param("travelClass", "INVALID_CLASS")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Invalid travel class")));
    }

    @Test
    @DisplayName("GET /api/trains/search maps optional filters and sorting correctly into request DTO")
    void searchTrains_MapsOptionalFiltersAndSorting() throws Exception {
        LocalDate date = LocalDate.of(2026, 11, 30);

        TrainSearchResponseDto mockResponse = TrainSearchResponseDto.builder()
                .fromStation(TrainStationDto.builder().code("NDLS").build())
                .toStation(TrainStationDto.builder().code("MMCT").build())
                .journeyDate(date)
                .totalTrainsFound(0)
                .trains(Collections.emptyList())
                .build();

        when(trainSearchService.searchTrains(any(TrainSearchRequestDto.class))).thenReturn(mockResponse);

        mockMvc.perform(get("/api/trains/search")
                        .param("from", "NDLS")
                        .param("to", "MMCT")
                        .param("date", "2026-11-30")
                        .param("travelClass", "3A")
                        .param("trainType", "RAJDHANI")
                        .param("sortBy", "fastest")
                        .param("maxDurationMinutes", "1000")
                        .param("maxPrice", "3500.00")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());

        ArgumentCaptor<TrainSearchRequestDto> captor = ArgumentCaptor.forClass(TrainSearchRequestDto.class);
        verify(trainSearchService).searchTrains(captor.capture());

        TrainSearchRequestDto captured = captor.getValue();
        assertEquals("NDLS", captured.getFromStation());
        assertEquals("MMCT", captured.getToStation());
        assertEquals(date, captured.getJourneyDate());
        assertEquals(RailwayClass.THIRD_AC, captured.getTravelClass());
        assertEquals(TrainType.RAJDHANI, captured.getTrainType());
        assertEquals("fastest", captured.getSortBy());
        assertEquals(1000, captured.getMaxDurationMinutes());
        assertEquals(new BigDecimal("3500.00"), captured.getMaxPrice());
    }

    @Test
    @DisplayName("GET /api/trains/{trainNumber} returns 200 for a known train")
    void getTrainDetails_KnownTrain_Returns200AndDetails() throws Exception {
        TrainDetailsDto details = TrainDetailsDto.builder()
                .trainNumber("12952")
                .trainName("Tejas Rajdhani Express")
                .trainType(TrainType.RAJDHANI)
                .originStation(TrainStationDto.builder().code("NDLS").build())
                .destinationStation(TrainStationDto.builder().code("MMCT").build())
                .departureTime(LocalTime.of(16, 55))
                .arrivalTime(LocalTime.of(8, 35))
                .durationMinutes(940)
                .formattedDuration("15h 40m")
                .distanceKm(1386)
                .stops(List.of(
                        TrainScheduleStopDto.builder().stopSequence(1).stationCode("NDLS").build(),
                        TrainScheduleStopDto.builder().stopSequence(2).stationCode("MMCT").build()
                ))
                .classesOffered(List.of(RailwayClass.FIRST_AC, RailwayClass.SECOND_AC, RailwayClass.THIRD_AC))
                .pantryCarAvailable(true)
                .cateringAvailable(true)
                .build();

        when(trainSearchService.getTrainDetails("12952")).thenReturn(Optional.of(details));

        mockMvc.perform(get("/api/trains/12952")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trainNumber").value("12952"))
                .andExpect(jsonPath("$.trainName").value("Tejas Rajdhani Express"))
                .andExpect(jsonPath("$.trainType").value("Rajdhani Express"))
                .andExpect(jsonPath("$.pantryCarAvailable").value(true))
                .andExpect(jsonPath("$.stops").isArray());
    }

    @Test
    @DisplayName("GET /api/trains/{trainNumber} returns 404 for an unknown train")
    void getTrainDetails_UnknownTrain_Returns404() throws Exception {
        when(trainSearchService.getTrainDetails("99999")).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/trains/99999")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Not Found"))
                .andExpect(jsonPath("$.message").value("Train not found with number: 99999"));
    }

    @Test
    @DisplayName("GET /api/trains/search when no trains match returns 200 with zero found and suggestions")
    void searchTrains_EmptyResults_Returns200WithSuggestions() throws Exception {
        LocalDate date = LocalDate.of(2026, 11, 30);

        TrainSearchResponseDto emptyResponse = TrainSearchResponseDto.builder()
                .fromStation(TrainStationDto.builder().code("PNBE").build())
                .toStation(TrainStationDto.builder().code("SBC").build())
                .journeyDate(date)
                .totalTrainsFound(0)
                .trains(Collections.emptyList())
                .alternativeSuggestions(List.of("No trains found operating between PNBE and SBC."))
                .build();

        when(trainSearchService.searchTrains(any(TrainSearchRequestDto.class))).thenReturn(emptyResponse);

        mockMvc.perform(get("/api/trains/search")
                        .param("from", "PNBE")
                        .param("to", "SBC")
                        .param("date", "2026-11-30")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalTrainsFound").value(0))
                .andExpect(jsonPath("$.trains").isEmpty())
                .andExpect(jsonPath("$.alternativeSuggestions[0]").isNotEmpty());
    }
}
