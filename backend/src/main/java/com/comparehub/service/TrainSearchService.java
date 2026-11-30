package com.comparehub.service;

import com.comparehub.dto.TrainDetailsDto;
import com.comparehub.dto.TrainSearchRequestDto;
import com.comparehub.dto.TrainSearchResponseDto;
import com.comparehub.dto.TrainStationDto;

import java.util.List;
import java.util.Optional;

/**
 * Service for searching trains, retrieving route timetables, and station suggestions.
 */
public interface TrainSearchService {

    /**
     * Search trains between origin and destination based on request criteria,
     * applying filters for train type, travel class, duration, price, and sorting.
     *
     * @param request search parameters
     * @return search response containing matching trains, summaries, and data provenance
     */
    TrainSearchResponseDto searchTrains(TrainSearchRequestDto request);

    /**
     * Retrieve complete schedule, intermediate stops, and amenities for a train number.
     *
     * @param trainNumber train number (e.g., "12952")
     * @return Optional containing train details if found
     */
    Optional<TrainDetailsDto> getTrainDetails(String trainNumber);

    /**
     * Autocomplete suggestions for stations by code, name, city, or state.
     *
     * @param query station search query
     * @return list of matching station suggestions
     */
    List<TrainStationDto> suggestStations(String query);
}
