package com.comparehub.provider;

import com.comparehub.dto.DataSourceDto;
import com.comparehub.dto.TrainClassFareDto;
import com.comparehub.dto.TrainDetailsDto;
import com.comparehub.dto.TrainSearchResultDto;
import com.comparehub.dto.TrainStationDto;
import com.comparehub.model.RailwayDataSourceType;
import com.comparehub.model.TrainType;
import com.comparehub.provider.impl.BenchmarkRailwayData;
import com.comparehub.provider.impl.BenchmarkTrainDataProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class BenchmarkTrainDataProviderTest {

    private BenchmarkTrainDataProvider provider;

    @BeforeEach
    void setUp() {
        provider = new BenchmarkTrainDataProvider();
    }

    @Test
    @DisplayName("Should return matching trains between valid stations with correct pricing and fastest flag")
    void searchTrains_ValidStations_ReturnsMatchingTrains() {
        // Monday date
        LocalDate mondayDate = LocalDate.of(2026, 11, 30);
        assertEquals(DayOfWeek.MONDAY, mondayDate.getDayOfWeek());

        List<TrainSearchResultDto> results = provider.searchTrains("NDLS", "MMCT", mondayDate);

        assertNotNull(results);
        assertEquals(2, results.size());

        // Check first train (Tejas Rajdhani 12952)
        TrainSearchResultDto fastestTrain = results.stream()
                .filter(t -> t.getTrainNumber().equals("12952"))
                .findFirst()
                .orElse(null);
        assertNotNull(fastestTrain);
        assertEquals("New Delhi - Mumbai Central Tejas Rajdhani Express", fastestTrain.getTrainName());
        assertEquals(TrainType.RAJDHANI, fastestTrain.getTrainType());
        assertEquals("NDLS", fastestTrain.getOriginStation().getCode());
        assertEquals("MMCT", fastestTrain.getDestinationStation().getCode());
        assertEquals(940, fastestTrain.getDurationMinutes());
        assertTrue(fastestTrain.isFastest(), "12952 (940 min) should be marked as fastest compared to 12954 (1010 min)");
        assertEquals(new BigDecimal("2090.00"), fastestTrain.getCheapestFare());

        // Check second train (August Kranti 12954)
        TrainSearchResultDto cheaperTrain = results.stream()
                .filter(t -> t.getTrainNumber().equals("12954"))
                .findFirst()
                .orElse(null);
        assertNotNull(cheaperTrain);
        assertFalse(cheaperTrain.isFastest());
        assertTrue(cheaperTrain.isCheapest(), "12954 has 3E at 1920.00 so should be marked cheapest");
        assertEquals(new BigDecimal("1920.00"), cheaperTrain.getCheapestFare());
        assertEquals("3E", cheaperTrain.getCheapestClass());
    }

    @Test
    @DisplayName("Should return empty list when no trains operate between given stations")
    void searchTrains_NoMatchingRoute_ReturnsEmptyList() {
        LocalDate date = LocalDate.of(2026, 11, 30);
        List<TrainSearchResultDto> results = provider.searchTrains("PNBE", "SBC", date);

        assertNotNull(results);
        assertTrue(results.isEmpty());
    }

    @Test
    @DisplayName("Should return empty list for invalid or identical stations")
    void searchTrains_InvalidOrIdenticalStations_ReturnsEmptyList() {
        LocalDate date = LocalDate.of(2026, 11, 30);

        assertTrue(provider.searchTrains(null, "MMCT", date).isEmpty());
        assertTrue(provider.searchTrains("NDLS", "", date).isEmpty());
        assertTrue(provider.searchTrains("  ", "MMCT", date).isEmpty());
        assertTrue(provider.searchTrains("NDLS", "NDLS", date).isEmpty());
        assertTrue(provider.searchTrains("ndls", "NDLS", date).isEmpty());
    }

    @Test
    @DisplayName("Should correctly filter trains based on journey date operating days")
    void searchTrains_FilteringByOperatingDays() {
        // MMCT -> ADI Vande Bharat (20901) runs MON-SAT, NOT on Sunday
        LocalDate sunday = LocalDate.of(2026, 11, 29);
        assertEquals(DayOfWeek.SUNDAY, sunday.getDayOfWeek());

        List<TrainSearchResultDto> sundayResults = provider.searchTrains("MMCT", "ADI", sunday);
        assertTrue(sundayResults.isEmpty(), "Vande Bharat does not operate on Sundays");

        LocalDate monday = LocalDate.of(2026, 11, 30);
        assertEquals(DayOfWeek.MONDAY, monday.getDayOfWeek());

        List<TrainSearchResultDto> mondayResults = provider.searchTrains("MMCT", "ADI", monday);
        assertEquals(1, mondayResults.size());
        assertEquals("20901", mondayResults.get(0).getTrainNumber());
        assertTrue(mondayResults.get(0).isOperatingOnDate());
    }

    @Test
    @DisplayName("Should retrieve train details with full schedule stops and metadata")
    void getTrainDetails_ValidNumber_ReturnsCompleteDetails() {
        Optional<TrainDetailsDto> detailsOpt = provider.getTrainDetails("12952");

        assertTrue(detailsOpt.isPresent());
        TrainDetailsDto details = detailsOpt.get();
        assertEquals("12952", details.getTrainNumber());
        assertEquals(TrainType.RAJDHANI, details.getTrainType());
        assertTrue(details.isPantryCarAvailable());
        assertTrue(details.isCateringAvailable());

        // Check stops
        assertNotNull(details.getStops());
        assertEquals(4, details.getStops().size());
        assertEquals("NDLS", details.getStops().get(0).getStationCode());
        assertEquals("KOTA", details.getStops().get(1).getStationCode());
        assertEquals("BRC", details.getStops().get(2).getStationCode());
        assertEquals("MMCT", details.getStops().get(3).getStationCode());

        // Check provenance
        assertNotNull(details.getDataSource());
        assertEquals(RailwayDataSourceType.SCHEDULE_BENCHMARK, details.getDataSource().getSourceType());
        assertFalse(details.getDataSource().isLiveData());
        assertNotNull(details.getDataSource().getDisclaimer());
    }

    @Test
    @DisplayName("Should return empty optional for unknown or null train number")
    void getTrainDetails_InvalidNumber_ReturnsEmpty() {
        assertTrue(provider.getTrainDetails("99999").isEmpty());
        assertTrue(provider.getTrainDetails(null).isEmpty());
        assertTrue(provider.getTrainDetails("   ").isEmpty());
    }

    @Test
    @DisplayName("Should suggest stations by code, name, city, or return hubs when empty")
    void suggestStations_MatchesKeywordsAndHandlesEmpty() {
        // Query matching city / name
        List<TrainStationDto> delhiMatches = provider.suggestStations("del");
        assertFalse(delhiMatches.isEmpty());
        assertTrue(delhiMatches.stream().anyMatch(s -> s.getCode().equals("NDLS")));

        // Query matching code
        List<TrainStationDto> mmctMatches = provider.suggestStations("MMCT");
        assertEquals(1, mmctMatches.size());
        assertEquals("MMCT", mmctMatches.get(0).getCode());

        // Query matching city
        List<TrainStationDto> mumbaiMatches = provider.suggestStations("mumbai");
        assertEquals(2, mumbaiMatches.size(), "Should match MMCT and CSMT in Mumbai");

        // Empty query returns major hubs
        List<TrainStationDto> defaultHubs = provider.suggestStations("");
        assertFalse(defaultHubs.isEmpty());
        assertTrue(defaultHubs.size() >= 5);
    }

    @Test
    @DisplayName("Should provide accurate benchmark metadata with disclaimers")
    void getDataSourceMetadata_ContainsBenchmarkProvenanceAndDisclaimer() {
        assertEquals("CompareHub Railway Schedule Benchmark Engine", provider.getProviderName());
        assertEquals(RailwayDataSourceType.SCHEDULE_BENCHMARK, provider.getDataSourceType());

        DataSourceDto metadata = provider.getDataSourceMetadata();
        assertNotNull(metadata);
        assertEquals(RailwayDataSourceType.SCHEDULE_BENCHMARK, metadata.getSourceType());
        assertEquals(provider.getProviderName(), metadata.getProviderName());
        assertFalse(metadata.isLiveData());
        assertNotNull(metadata.getRetrievedAt());
        assertNotNull(metadata.getDisclaimer());
        assertTrue(metadata.getDisclaimer().contains("illustrative estimates"));
        assertTrue(metadata.getDisclaimer().contains("NOT live railway or IRCTC data"));
    }

    @Test
    @DisplayName("Ensures benchmark results strictly use SCHEDULE_ESTIMATE and never claim live seat availability")
    void benchmarkResults_NeverClaimLiveSeatAvailability() {
        LocalDate monday = LocalDate.of(2026, 11, 30);
        List<TrainSearchResultDto> results = provider.searchTrains("NDLS", "MMCT", monday);

        assertFalse(results.isEmpty());
        for (TrainSearchResultDto train : results) {
            assertNotNull(train.getClasses());
            assertFalse(train.getClasses().isEmpty());
            for (TrainClassFareDto fare : train.getClasses()) {
                assertEquals(BenchmarkRailwayData.SCHEDULE_ESTIMATE_STATUS, fare.getAvailabilityStatus());
                assertNotEquals("AVAILABLE_SEATS_CONFIRMED", fare.getAvailabilityStatus());
                assertNotNull(fare.getBaseFare());
                assertTrue(fare.getBaseFare().compareTo(BigDecimal.ZERO) > 0);
            }
        }
    }
}
