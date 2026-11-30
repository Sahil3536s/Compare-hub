package com.comparehub.service;

import com.comparehub.dto.TrainSearchRequestDto;
import com.comparehub.dto.TrainSearchResponseDto;
import com.comparehub.dto.TrainSearchResultDto;
import com.comparehub.exception.BadRequestException;
import com.comparehub.model.RailwayClass;
import com.comparehub.model.RailwayDataSourceType;
import com.comparehub.model.TrainType;
import com.comparehub.provider.TrainDataProvider;
import com.comparehub.provider.impl.BenchmarkTrainDataProvider;
import com.comparehub.service.impl.TrainSearchServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TrainSearchServiceTest {

    private TrainSearchService trainSearchService;
    private TrainDataProvider dataProvider;

    @BeforeEach
    void setUp() {
        dataProvider = new BenchmarkTrainDataProvider();
        trainSearchService = new TrainSearchServiceImpl(dataProvider);
    }

    @Test
    @DisplayName("Successful train search returns populated response with correct summaries and provenance")
    void searchTrains_SuccessfulSearch_ReturnsPopulatedResponse() {
        LocalDate journeyDate = LocalDate.of(2026, 11, 30); // Monday

        TrainSearchRequestDto request = TrainSearchRequestDto.builder()
                .fromStation("NDLS")
                .toStation("MMCT")
                .journeyDate(journeyDate)
                .build();

        TrainSearchResponseDto response = trainSearchService.searchTrains(request);

        assertNotNull(response);
        assertEquals("NDLS", response.getFromStation().getCode());
        assertEquals("MMCT", response.getToStation().getCode());
        assertEquals(journeyDate, response.getJourneyDate());
        assertEquals(2, response.getTotalTrainsFound());
        assertEquals(new BigDecimal("1920.00"), response.getCheapestPrice());
        assertEquals("3E", response.getCheapestClass());
        assertEquals(940, response.getFastestDurationMinutes());

        assertNotNull(response.getDataSource());
        assertEquals(RailwayDataSourceType.SCHEDULE_BENCHMARK, response.getDataSource().getSourceType());
        assertFalse(response.getDataSource().isLiveData());
        assertNotNull(response.getDataSource().getDisclaimer());
    }

    @Test
    @DisplayName("Should reject search when origin and destination are identical")
    void searchTrains_SameOriginAndDestination_ThrowsBadRequestException() {
        TrainSearchRequestDto request = TrainSearchRequestDto.builder()
                .fromStation("NDLS")
                .toStation("ndls")
                .journeyDate(LocalDate.of(2026, 11, 30))
                .build();

        BadRequestException ex = assertThrows(BadRequestException.class, () ->
                trainSearchService.searchTrains(request));
        assertTrue(ex.getMessage().contains("identical"));
    }

    @Test
    @DisplayName("Should reject search when station codes or journey date are missing")
    void searchTrains_MissingFields_ThrowsBadRequestException() {
        assertThrows(BadRequestException.class, () ->
                trainSearchService.searchTrains(null));

        assertThrows(BadRequestException.class, () ->
                trainSearchService.searchTrains(TrainSearchRequestDto.builder()
                        .fromStation("")
                        .toStation("MMCT")
                        .journeyDate(LocalDate.of(2026, 11, 30))
                        .build()));

        assertThrows(BadRequestException.class, () ->
                trainSearchService.searchTrains(TrainSearchRequestDto.builder()
                        .fromStation("NDLS")
                        .toStation("  ")
                        .journeyDate(LocalDate.of(2026, 11, 30))
                        .build()));

        assertThrows(BadRequestException.class, () ->
                trainSearchService.searchTrains(TrainSearchRequestDto.builder()
                        .fromStation("NDLS")
                        .toStation("MMCT")
                        .journeyDate(null)
                        .build()));
    }

    @Test
    @DisplayName("Should correctly filter by train type")
    void searchTrains_TrainTypeFilter() {
        LocalDate journeyDate = LocalDate.of(2026, 11, 30);

        // Search NDLS to CSMT which has Punjab Mail (SUPERFAST)
        TrainSearchRequestDto request = TrainSearchRequestDto.builder()
                .fromStation("NDLS")
                .toStation("CSMT")
                .journeyDate(journeyDate)
                .trainType(TrainType.SUPERFAST)
                .build();

        TrainSearchResponseDto response = trainSearchService.searchTrains(request);
        assertEquals(1, response.getTotalTrainsFound());
        assertEquals("12138", response.getTrains().get(0).getTrainNumber());

        // Now filter for VANDE_BHARAT on the same route where none exists
        TrainSearchRequestDto vbRequest = TrainSearchRequestDto.builder()
                .fromStation("NDLS")
                .toStation("CSMT")
                .journeyDate(journeyDate)
                .trainType(TrainType.VANDE_BHARAT)
                .build();

        TrainSearchResponseDto vbResponse = trainSearchService.searchTrains(vbRequest);
        assertEquals(0, vbResponse.getTotalTrainsFound());
        assertFalse(vbResponse.getAlternativeSuggestions().isEmpty());
    }

    @Test
    @DisplayName("Should correctly filter by travel class")
    void searchTrains_TravelClassFilter() {
        LocalDate journeyDate = LocalDate.of(2026, 11, 30);

        // 3E (Third AC Economy) is only offered on August Kranti (12954), not Tejas Rajdhani (12952)
        TrainSearchRequestDto request = TrainSearchRequestDto.builder()
                .fromStation("NDLS")
                .toStation("MMCT")
                .journeyDate(journeyDate)
                .travelClass(RailwayClass.THIRD_AC_ECONOMY)
                .build();

        TrainSearchResponseDto response = trainSearchService.searchTrains(request);
        assertEquals(1, response.getTotalTrainsFound());
        assertEquals("12954", response.getTrains().get(0).getTrainNumber());
        assertEquals(new BigDecimal("1920.00"), response.getCheapestPrice());
        assertEquals("3E", response.getCheapestClass());
    }

    @Test
    @DisplayName("Should filter by maximum duration and maximum fare")
    void searchTrains_MaxDurationAndMaxPriceFilters() {
        LocalDate journeyDate = LocalDate.of(2026, 11, 30);

        // Filter duration: max 950 mins (Tejas Rajdhani is 940 mins, August Kranti is 1010 mins)
        TrainSearchRequestDto durationRequest = TrainSearchRequestDto.builder()
                .fromStation("NDLS")
                .toStation("MMCT")
                .journeyDate(journeyDate)
                .maxDurationMinutes(950)
                .build();

        TrainSearchResponseDto durationResponse = trainSearchService.searchTrains(durationRequest);
        assertEquals(1, durationResponse.getTotalTrainsFound());
        assertEquals("12952", durationResponse.getTrains().get(0).getTrainNumber());

        // Filter price: max 2000.00 (August Kranti cheapest is 1920.00, Tejas Rajdhani cheapest is 2090.00)
        TrainSearchRequestDto priceRequest = TrainSearchRequestDto.builder()
                .fromStation("NDLS")
                .toStation("MMCT")
                .journeyDate(journeyDate)
                .maxPrice(new BigDecimal("2000.00"))
                .build();

        TrainSearchResponseDto priceResponse = trainSearchService.searchTrains(priceRequest);
        assertEquals(1, priceResponse.getTotalTrainsFound());
        assertEquals("12954", priceResponse.getTrains().get(0).getTrainNumber());
    }

    @Test
    @DisplayName("Should support sorting by duration and departure time")
    void searchTrains_SortingOptions() {
        LocalDate journeyDate = LocalDate.of(2026, 11, 30);

        // Sort by duration (fastest first: 12952 with 940m before 12954 with 1010m)
        TrainSearchRequestDto fastestRequest = TrainSearchRequestDto.builder()
                .fromStation("NDLS")
                .toStation("MMCT")
                .journeyDate(journeyDate)
                .sortBy("fastest")
                .build();

        List<TrainSearchResultDto> durationSorted = trainSearchService.searchTrains(fastestRequest).getTrains();
        assertEquals("12952", durationSorted.get(0).getTrainNumber());
        assertEquals("12954", durationSorted.get(1).getTrainNumber());

        // Sort by departure time (earliest first: 12952 at 16:55 before 12954 at 17:15)
        TrainSearchRequestDto depRequest = TrainSearchRequestDto.builder()
                .fromStation("NDLS")
                .toStation("MMCT")
                .journeyDate(journeyDate)
                .sortBy("departure")
                .build();

        List<TrainSearchResultDto> depSorted = trainSearchService.searchTrains(depRequest).getTrains();
        assertEquals("12952", depSorted.get(0).getTrainNumber());
        assertEquals("12954", depSorted.get(1).getTrainNumber());

        // Sort by price descending (highest first: 12952 at 2090.00 before 12954 at 1920.00)
        TrainSearchRequestDto priceDescRequest = TrainSearchRequestDto.builder()
                .fromStation("NDLS")
                .toStation("MMCT")
                .journeyDate(journeyDate)
                .sortBy("price_desc")
                .build();

        List<TrainSearchResultDto> priceDescSorted = trainSearchService.searchTrains(priceDescRequest).getTrains();
        assertEquals("12952", priceDescSorted.get(0).getTrainNumber());
        assertEquals("12954", priceDescSorted.get(1).getTrainNumber());
    }

    @Test
    @DisplayName("Should return clean empty response with alternative suggestions when no trains match")
    void searchTrains_NoMatchingRoute_ReturnsCleanEmptyResponse() {
        TrainSearchRequestDto request = TrainSearchRequestDto.builder()
                .fromStation("PNBE")
                .toStation("SBC")
                .journeyDate(LocalDate.of(2026, 11, 30))
                .build();

        TrainSearchResponseDto response = trainSearchService.searchTrains(request);
        assertNotNull(response);
        assertEquals(0, response.getTotalTrainsFound());
        assertTrue(response.getTrains().isEmpty());
        assertNull(response.getCheapestPrice());
        assertEquals(0, response.getFastestDurationMinutes());
        assertFalse(response.getAlternativeSuggestions().isEmpty());
        assertNotNull(response.getDataSource());
        assertFalse(response.getDataSource().isLiveData());
    }

    @Test
    @DisplayName("Should delegate train details and station suggestions safely")
    void trainDetailsAndStationSuggestions_DelegatesToProvider() {
        assertTrue(trainSearchService.getTrainDetails("12952").isPresent());
        assertTrue(trainSearchService.getTrainDetails("").isEmpty());
        assertTrue(trainSearchService.getTrainDetails(null).isEmpty());

        assertFalse(trainSearchService.suggestStations("mumbai").isEmpty());
    }
}
