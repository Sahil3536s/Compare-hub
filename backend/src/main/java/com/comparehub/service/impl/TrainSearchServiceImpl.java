package com.comparehub.service.impl;

import com.comparehub.dto.DataSourceDto;
import com.comparehub.dto.TrainClassFareDto;
import com.comparehub.dto.TrainDetailsDto;
import com.comparehub.dto.TrainSearchRequestDto;
import com.comparehub.dto.TrainSearchResponseDto;
import com.comparehub.dto.TrainSearchResultDto;
import com.comparehub.dto.TrainStationDto;
import com.comparehub.exception.BadRequestException;
import com.comparehub.model.RailwayClass;
import com.comparehub.provider.TrainDataProvider;
import com.comparehub.service.TrainSearchService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Business service implementation for Smart Train search, filtering, sorting, and aggregations.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TrainSearchServiceImpl implements TrainSearchService {

    private final TrainDataProvider trainDataProvider;

    @Override
    public TrainSearchResponseDto searchTrains(TrainSearchRequestDto request) {
        validateRequest(request);

        String origin = request.getFromStation().trim().toUpperCase();
        String destination = request.getToStation().trim().toUpperCase();

        log.info("Searching trains from {} to {} on {}", origin, destination, request.getJourneyDate());

        // Resolve station details
        TrainStationDto fromStationDto = resolveStation(origin);
        TrainStationDto toStationDto = resolveStation(destination);

        // Retrieve raw train results and provenance metadata from provider
        List<TrainSearchResultDto> rawResults = trainDataProvider.searchTrains(origin, destination, request.getJourneyDate());
        DataSourceDto dataSource = trainDataProvider.getDataSourceMetadata();

        if (rawResults == null || rawResults.isEmpty()) {
            return buildEmptyResponse(fromStationDto, toStationDto, request, dataSource,
                    List.of("No trains found operating between " + origin + " and " + destination + " on " + request.getJourneyDate() + ". Consider checking nearby dates or major connecting hubs."));
        }

        // Apply filters
        List<TrainSearchResultDto> filteredResults = applyFilters(rawResults, request);

        if (filteredResults.isEmpty()) {
            return buildEmptyResponse(fromStationDto, toStationDto, request, dataSource,
                    List.of("No trains match your specified filter criteria (train type, class, max price, or max duration). Try relaxing the filter constraints."));
        }

        // Apply sorting
        List<TrainSearchResultDto> sortedResults = applySorting(filteredResults, request.getSortBy(), request.getTravelClass());

        // Recalculate fastest and cheapest flags across the filtered and sorted results
        recalculateHighlights(sortedResults, request.getTravelClass());

        // Compute summary metrics
        BigDecimal cheapestPrice = null;
        String cheapestClass = null;
        int fastestDurationMinutes = Integer.MAX_VALUE;

        for (TrainSearchResultDto train : sortedResults) {
            BigDecimal trainFare = getEffectiveFare(train, request.getTravelClass());
            if (trainFare != null && (cheapestPrice == null || trainFare.compareTo(cheapestPrice) < 0)) {
                cheapestPrice = trainFare;
                cheapestClass = (request.getTravelClass() != null)
                        ? request.getTravelClass().getCode()
                        : train.getCheapestClass();
            }
            if (train.getDurationMinutes() < fastestDurationMinutes) {
                fastestDurationMinutes = train.getDurationMinutes();
            }
        }

        if (fastestDurationMinutes == Integer.MAX_VALUE) {
            fastestDurationMinutes = 0;
        }

        return TrainSearchResponseDto.builder()
                .fromStation(fromStationDto)
                .toStation(toStationDto)
                .journeyDate(request.getJourneyDate())
                .totalTrainsFound(sortedResults.size())
                .cheapestPrice(cheapestPrice)
                .cheapestClass(cheapestClass)
                .fastestDurationMinutes(fastestDurationMinutes)
                .trains(sortedResults)
                .alternativeSuggestions(Collections.emptyList())
                .dataSource(dataSource)
                .build();
    }

    @Override
    public Optional<TrainDetailsDto> getTrainDetails(String trainNumber) {
        if (trainNumber == null || trainNumber.isBlank()) {
            return Optional.empty();
        }
        return trainDataProvider.getTrainDetails(trainNumber.trim());
    }

    @Override
    public List<TrainStationDto> suggestStations(String query) {
        return trainDataProvider.suggestStations(query);
    }

    private void validateRequest(TrainSearchRequestDto request) {
        if (request == null) {
            throw new BadRequestException("Train search request cannot be null");
        }
        if (request.getFromStation() == null || request.getFromStation().isBlank()) {
            throw new BadRequestException("Origin station code is required");
        }
        if (request.getToStation() == null || request.getToStation().isBlank()) {
            throw new BadRequestException("Destination station code is required");
        }

        String origin = request.getFromStation().trim().toUpperCase();
        String destination = request.getToStation().trim().toUpperCase();

        if (origin.equals(destination)) {
            throw new BadRequestException("Origin and destination stations cannot be identical: " + origin);
        }
        if (request.getJourneyDate() == null) {
            throw new BadRequestException("Journey date is required");
        }
    }

    private TrainStationDto resolveStation(String code) {
        List<TrainStationDto> suggestions = trainDataProvider.suggestStations(code);
        if (suggestions != null) {
            for (TrainStationDto s : suggestions) {
                if (s.getCode() != null && s.getCode().equalsIgnoreCase(code)) {
                    return s;
                }
            }
        }
        return TrainStationDto.builder().code(code).name(code).displayName(code).build();
    }

    private List<TrainSearchResultDto> applyFilters(List<TrainSearchResultDto> list, TrainSearchRequestDto request) {
        return list.stream()
                // Filter by train type
                .filter(t -> request.getTrainType() == null || t.getTrainType() == request.getTrainType())
                // Filter by travel class
                .filter(t -> {
                    if (request.getTravelClass() == null) {
                        return true;
                    }
                    if (t.getClasses() == null) {
                        return false;
                    }
                    return t.getClasses().stream()
                            .anyMatch(c -> c.getRailwayClass() == request.getTravelClass());
                })
                // Filter by max duration
                .filter(t -> request.getMaxDurationMinutes() == null || t.getDurationMinutes() <= request.getMaxDurationMinutes())
                // Filter by max price
                .filter(t -> {
                    if (request.getMaxPrice() == null) {
                        return true;
                    }
                    BigDecimal effectiveFare = getEffectiveFare(t, request.getTravelClass());
                    return effectiveFare != null && effectiveFare.compareTo(request.getMaxPrice()) <= 0;
                })
                .toList();
    }

    private List<TrainSearchResultDto> applySorting(List<TrainSearchResultDto> list, String sortBy, RailwayClass travelClass) {
        List<TrainSearchResultDto> modifiableList = new ArrayList<>(list);
        String sort = (sortBy != null) ? sortBy.trim().toLowerCase() : "cheapest";

        switch (sort) {
            case "fastest":
            case "duration":
                modifiableList.sort(Comparator.comparingInt(TrainSearchResultDto::getDurationMinutes));
                break;
            case "departure":
            case "departure_time":
                modifiableList.sort(Comparator.comparing(TrainSearchResultDto::getDepartureTime, Comparator.nullsLast(Comparator.naturalOrder())));
                break;
            case "arrival":
            case "arrival_time":
                modifiableList.sort(Comparator.comparing(TrainSearchResultDto::getArrivalTime, Comparator.nullsLast(Comparator.naturalOrder())));
                break;
            case "price_desc":
                modifiableList.sort((a, b) -> {
                    BigDecimal fareA = getEffectiveFare(a, travelClass);
                    BigDecimal fareB = getEffectiveFare(b, travelClass);
                    if (fareA == null && fareB == null) return 0;
                    if (fareA == null) return 1;
                    if (fareB == null) return -1;
                    return fareB.compareTo(fareA);
                });
                break;
            case "cheapest":
            case "fare":
            case "price_asc":
            default:
                modifiableList.sort((a, b) -> {
                    BigDecimal fareA = getEffectiveFare(a, travelClass);
                    BigDecimal fareB = getEffectiveFare(b, travelClass);
                    if (fareA == null && fareB == null) return 0;
                    if (fareA == null) return 1;
                    if (fareB == null) return -1;
                    return fareA.compareTo(fareB);
                });
                break;
        }

        return modifiableList;
    }

    private void recalculateHighlights(List<TrainSearchResultDto> list, RailwayClass travelClass) {
        if (list.isEmpty()) {
            return;
        }

        int minDuration = list.stream()
                .mapToInt(TrainSearchResultDto::getDurationMinutes)
                .min()
                .orElse(Integer.MAX_VALUE);

        BigDecimal minFare = list.stream()
                .map(t -> getEffectiveFare(t, travelClass))
                .filter(f -> f != null)
                .min(Comparator.naturalOrder())
                .orElse(null);

        for (TrainSearchResultDto train : list) {
            train.setFastest(train.getDurationMinutes() == minDuration);
            BigDecimal fare = getEffectiveFare(train, travelClass);
            train.setCheapest(minFare != null && fare != null && minFare.compareTo(fare) == 0);
        }
    }

    private BigDecimal getEffectiveFare(TrainSearchResultDto train, RailwayClass travelClass) {
        if (train == null || train.getClasses() == null || train.getClasses().isEmpty()) {
            return train != null ? train.getCheapestFare() : null;
        }

        if (travelClass != null) {
            for (TrainClassFareDto cf : train.getClasses()) {
                if (cf.getRailwayClass() == travelClass) {
                    return cf.getBaseFare();
                }
            }
            return null;
        }

        return train.getCheapestFare();
    }

    private TrainSearchResponseDto buildEmptyResponse(TrainStationDto fromStation,
                                                     TrainStationDto toStation,
                                                     TrainSearchRequestDto request,
                                                     DataSourceDto dataSource,
                                                     List<String> suggestions) {
        return TrainSearchResponseDto.builder()
                .fromStation(fromStation)
                .toStation(toStation)
                .journeyDate(request.getJourneyDate())
                .totalTrainsFound(0)
                .cheapestPrice(null)
                .cheapestClass(null)
                .fastestDurationMinutes(0)
                .trains(Collections.emptyList())
                .alternativeSuggestions(suggestions)
                .dataSource(dataSource)
                .build();
    }
}
