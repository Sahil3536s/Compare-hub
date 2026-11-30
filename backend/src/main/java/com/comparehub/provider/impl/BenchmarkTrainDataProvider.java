package com.comparehub.provider.impl;

import com.comparehub.dto.DataSourceDto;
import com.comparehub.dto.TrainClassFareDto;
import com.comparehub.dto.TrainDetailsDto;
import com.comparehub.dto.TrainSearchResultDto;
import com.comparehub.dto.TrainStationDto;
import com.comparehub.model.RailwayClass;
import com.comparehub.model.RailwayDataSourceType;
import com.comparehub.provider.TrainDataProvider;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Benchmark in-memory railway data provider for development, testing, and offline fallback.
 * Strictly presents illustrative schedule estimates and does not claim live seat availability.
 */
@Slf4j
@Component
public class BenchmarkTrainDataProvider implements TrainDataProvider {

    public static final String PROVIDER_NAME = "CompareHub Railway Schedule Benchmark Engine";

    @Override
    public String getProviderName() {
        return PROVIDER_NAME;
    }

    @Override
    public RailwayDataSourceType getDataSourceType() {
        return RailwayDataSourceType.SCHEDULE_BENCHMARK;
    }

    @Override
    public DataSourceDto getDataSourceMetadata() {
        return DataSourceDto.builder()
                .sourceType(RailwayDataSourceType.SCHEDULE_BENCHMARK)
                .providerName(getProviderName())
                .retrievedAt(Instant.now())
                .isLiveData(false)
                .freshnessInfo("Offline benchmark timetable dataset")
                .disclaimer(BenchmarkRailwayData.BENCHMARK_DISCLAIMER)
                .build();
    }

    @Override
    public List<TrainSearchResultDto> searchTrains(String fromStation, String toStation, LocalDate journeyDate) {
        if (fromStation == null || toStation == null || fromStation.isBlank() || toStation.isBlank()) {
            log.debug("Invalid train search query: fromStation or toStation is empty");
            return Collections.emptyList();
        }

        String origin = fromStation.trim().toUpperCase();
        String destination = toStation.trim().toUpperCase();

        if (origin.equals(destination)) {
            log.debug("Origin and destination cannot be identical: {}", origin);
            return Collections.emptyList();
        }

        TrainStationDto originStation = BenchmarkRailwayData.getStation(origin);
        TrainStationDto destStation = BenchmarkRailwayData.getStation(destination);

        // Fallback for unindexed station codes to avoid losing query context
        if (originStation == null) {
            originStation = TrainStationDto.builder().code(origin).name(origin).displayName(origin).build();
        }
        if (destStation == null) {
            destStation = TrainStationDto.builder().code(destination).name(destination).displayName(destination).build();
        }

        final TrainStationDto finalOrigin = originStation;
        final TrainStationDto finalDest = destStation;

        // Filter matching trains
        List<BenchmarkRailwayData.BenchmarkTrainRecord> matchingRecords = BenchmarkRailwayData.getTrains().stream()
                .filter(t -> t.originStationCode().equalsIgnoreCase(origin) && t.destinationStationCode().equalsIgnoreCase(destination))
                .filter(t -> {
                    if (journeyDate == null) {
                        return true;
                    }
                    String dayOfWeek = journeyDate.getDayOfWeek().name().substring(0, 3);
                    return t.runsOnDay(dayOfWeek);
                })
                .toList();

        if (matchingRecords.isEmpty()) {
            return Collections.emptyList();
        }

        // Map to Search Result DTOs
        List<TrainSearchResultDto> results = new ArrayList<>();
        for (BenchmarkRailwayData.BenchmarkTrainRecord rec : matchingRecords) {
            BigDecimal minFare = null;
            String cheapestClassCode = null;

            if (rec.classes() != null && !rec.classes().isEmpty()) {
                for (TrainClassFareDto cf : rec.classes()) {
                    if (minFare == null || (cf.getBaseFare() != null && cf.getBaseFare().compareTo(minFare) < 0)) {
                        minFare = cf.getBaseFare();
                        cheapestClassCode = cf.getClassCode();
                    }
                }
            }

            TrainSearchResultDto dto = TrainSearchResultDto.builder()
                    .trainNumber(rec.trainNumber())
                    .trainName(rec.trainName())
                    .trainType(rec.trainType())
                    .originStation(finalOrigin)
                    .destinationStation(finalDest)
                    .departureTime(rec.departureTime())
                    .arrivalTime(rec.arrivalTime())
                    .durationMinutes(rec.durationMinutes())
                    .formattedDuration(rec.formattedDuration())
                    .distanceKm(rec.distanceKm())
                    .runsOnDays(new ArrayList<>(rec.runsOnDays()))
                    .operatingOnDate(true)
                    .classes(rec.classes())
                    .cheapestFare(minFare)
                    .cheapestClass(cheapestClassCode)
                    .isFastest(false)
                    .isCheapest(false)
                    .build();

            results.add(dto);
        }

        // Determine fastest and cheapest flags across the search results
        int minDuration = results.stream()
                .mapToInt(TrainSearchResultDto::getDurationMinutes)
                .min()
                .orElse(Integer.MAX_VALUE);

        BigDecimal lowestPrice = results.stream()
                .map(TrainSearchResultDto::getCheapestFare)
                .filter(f -> f != null)
                .min(Comparator.naturalOrder())
                .orElse(null);

        for (TrainSearchResultDto r : results) {
            if (r.getDurationMinutes() == minDuration) {
                r.setFastest(true);
            }
            if (lowestPrice != null && lowestPrice.compareTo(r.getCheapestFare()) == 0) {
                r.setCheapest(true);
            }
        }

        return results;
    }

    @Override
    public Optional<TrainDetailsDto> getTrainDetails(String trainNumber) {
        if (trainNumber == null || trainNumber.isBlank()) {
            return Optional.empty();
        }

        String normalizedNumber = trainNumber.trim();
        return BenchmarkRailwayData.getTrains().stream()
                .filter(t -> t.trainNumber().equalsIgnoreCase(normalizedNumber))
                .findFirst()
                .map(rec -> {
                    TrainStationDto originStation = BenchmarkRailwayData.getStation(rec.originStationCode());
                    TrainStationDto destStation = BenchmarkRailwayData.getStation(rec.destinationStationCode());

                    List<RailwayClass> offeredClasses = (rec.classes() != null)
                            ? rec.classes().stream().map(TrainClassFareDto::getRailwayClass).toList()
                            : Collections.emptyList();

                    return TrainDetailsDto.builder()
                            .trainNumber(rec.trainNumber())
                            .trainName(rec.trainName())
                            .trainType(rec.trainType())
                            .originStation(originStation != null ? originStation : TrainStationDto.builder().code(rec.originStationCode()).build())
                            .destinationStation(destStation != null ? destStation : TrainStationDto.builder().code(rec.destinationStationCode()).build())
                            .departureTime(rec.departureTime())
                            .arrivalTime(rec.arrivalTime())
                            .durationMinutes(rec.durationMinutes())
                            .formattedDuration(rec.formattedDuration())
                            .distanceKm(rec.distanceKm())
                            .runsOnDays(new ArrayList<>(rec.runsOnDays()))
                            .stops(rec.stops())
                            .classesOffered(offeredClasses)
                            .pantryCarAvailable(rec.pantryCarAvailable())
                            .cateringAvailable(rec.cateringAvailable())
                            .dataSource(getDataSourceMetadata())
                            .build();
                });
    }

    @Override
    public List<TrainStationDto> suggestStations(String query) {
        if (query == null || query.isBlank()) {
            // Return top popular railway hubs if query is empty
            return List.of("NDLS", "MMCT", "CSMT", "HWH", "SBC", "MAS").stream()
                    .map(BenchmarkRailwayData::getStation)
                    .filter(s -> s != null)
                    .collect(Collectors.toList());
        }

        String q = query.trim().toLowerCase();
        return BenchmarkRailwayData.getStations().values().stream()
                .filter(s -> (s.getCode() != null && s.getCode().toLowerCase().contains(q)) ||
                             (s.getName() != null && s.getName().toLowerCase().contains(q)) ||
                             (s.getCityName() != null && s.getCityName().toLowerCase().contains(q)) ||
                             (s.getState() != null && s.getState().toLowerCase().contains(q)))
                .limit(10)
                .collect(Collectors.toList());
    }
}
