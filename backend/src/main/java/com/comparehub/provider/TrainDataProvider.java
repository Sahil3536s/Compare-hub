package com.comparehub.provider;

import com.comparehub.dto.DataSourceDto;
import com.comparehub.dto.TrainDetailsDto;
import com.comparehub.dto.TrainSearchRequestDto;
import com.comparehub.dto.TrainSearchResultDto;
import com.comparehub.dto.TrainStationDto;
import com.comparehub.model.RailwayDataSourceType;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * Universal railway data provider interface.
 * Decouples the Smart Train service from underlying data providers (offline benchmark, mock, or live partner feeds).
 */
public interface TrainDataProvider {

    /**
     * Unique identifier for the provider.
     */
    String getProviderName();

    /**
     * Data provenance tier (DEMO, SCHEDULE_BENCHMARK, LIVE_PARTNER_FEED).
     */
    RailwayDataSourceType getDataSourceType();

    /**
     * Data transparency metadata including source type, retrieval timestamp, and benchmark disclaimers.
     */
    DataSourceDto getDataSourceMetadata();

    /**
     * Search trains operating between two stations for a specific journey date.
     *
     * @param fromStation Origin station code (e.g. "NDLS")
     * @param toStation   Destination station code (e.g. "MMCT")
     * @param journeyDate Date of journey
     * @return List of matching train search results with class-wise fare options
     */
    List<TrainSearchResultDto> searchTrains(String fromStation, String toStation, LocalDate journeyDate);

    /**
     * Overloaded train search taking a structured request DTO.
     */
    default List<TrainSearchResultDto> searchTrains(TrainSearchRequestDto request) {
        if (request == null) {
            return Collections.emptyList();
        }
        return searchTrains(request.getFromStation(), request.getToStation(), request.getJourneyDate());
    }

    /**
     * Retrieve complete timetable, halt details, and amenities for a train number.
     *
     * @param trainNumber Train number (e.g. "12952")
     * @return Optional containing train details if found
     */
    Optional<TrainDetailsDto> getTrainDetails(String trainNumber);

    /**
     * Autocomplete / suggest stations matching search text.
     *
     * @param query Station name, code, or city fragment
     * @return List of matching station suggestions
     */
    List<TrainStationDto> suggestStations(String query);
}
