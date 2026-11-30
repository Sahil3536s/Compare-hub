package com.comparehub.controller;

import com.comparehub.dto.TrainDetailsDto;
import com.comparehub.dto.TrainSearchRequestDto;
import com.comparehub.dto.TrainSearchResponseDto;
import com.comparehub.dto.TrainStationDto;
import com.comparehub.exception.BadRequestException;
import com.comparehub.exception.ResourceNotFoundException;
import com.comparehub.model.RailwayClass;
import com.comparehub.model.TrainType;
import com.comparehub.service.TrainSearchService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * REST controller for Smart Train search, station autocomplete, and timetable details.
 */
@Slf4j
@RestController
@RequestMapping("/api/trains")
@RequiredArgsConstructor
public class TrainSearchController {

    private final TrainSearchService trainSearchService;

    /**
     * Autocomplete station suggestions by query text.
     * GET /api/trains/stations?q={query}
     */
    @GetMapping("/stations")
    public ResponseEntity<List<TrainStationDto>> suggestStations(
            @RequestParam(value = "q", required = false) String q,
            @RequestParam(value = "query", required = false) String query) {

        String searchTerm = (q != null && !q.isBlank()) ? q : (query != null ? query : "");
        List<TrainStationDto> stations = trainSearchService.suggestStations(searchTerm);
        return ResponseEntity.ok(stations);
    }

    /**
     * Search trains between two stations for a journey date with optional filters and sorting.
     * GET /api/trains/search?from=NDLS&to=MMCT&date=YYYY-MM-DD
     */
    @GetMapping("/search")
    public ResponseEntity<TrainSearchResponseDto> searchTrains(
            @RequestParam(value = "from", required = false) String from,
            @RequestParam(value = "to", required = false) String to,
            @RequestParam(value = "date", required = false) String date,
            @RequestParam(value = "travelClass", required = false) String travelClass,
            @RequestParam(value = "trainType", required = false) String trainType,
            @RequestParam(value = "sortBy", required = false, defaultValue = "cheapest") String sortBy,
            @RequestParam(value = "maxDurationMinutes", required = false) Integer maxDurationMinutes,
            @RequestParam(value = "maxPrice", required = false) BigDecimal maxPrice) {

        if (from == null || from.isBlank()) {
            throw new BadRequestException("Origin station code ('from') is required");
        }
        if (to == null || to.isBlank()) {
            throw new BadRequestException("Destination station code ('to') is required");
        }
        if (date == null || date.isBlank()) {
            throw new BadRequestException("Journey date ('date') is required");
        }

        LocalDate journeyDate;
        try {
            journeyDate = LocalDate.parse(date.trim());
        } catch (DateTimeParseException e) {
            throw new BadRequestException("Invalid journey date format. Expected ISO-8601 YYYY-MM-DD: " + date);
        }

        RailwayClass parsedClass = null;
        if (travelClass != null && !travelClass.isBlank()) {
            try {
                parsedClass = RailwayClass.fromCode(travelClass.trim());
            } catch (IllegalArgumentException e) {
                throw new BadRequestException("Invalid travel class: " + travelClass);
            }
        }

        TrainType parsedTrainType = null;
        if (trainType != null && !trainType.isBlank()) {
            try {
                parsedTrainType = TrainType.fromString(trainType.trim());
            } catch (IllegalArgumentException e) {
                throw new BadRequestException("Invalid train type: " + trainType);
            }
        }

        TrainSearchRequestDto request = TrainSearchRequestDto.builder()
                .fromStation(from.trim())
                .toStation(to.trim())
                .journeyDate(journeyDate)
                .travelClass(parsedClass)
                .trainType(parsedTrainType)
                .sortBy(sortBy)
                .maxDurationMinutes(maxDurationMinutes)
                .maxPrice(maxPrice)
                .build();

        TrainSearchResponseDto response = trainSearchService.searchTrains(request);
        return ResponseEntity.ok(response);
    }

    /**
     * Retrieve complete schedule, stops, and amenities for a specific train number.
     * GET /api/trains/{trainNumber}
     */
    @GetMapping("/{trainNumber}")
    public ResponseEntity<TrainDetailsDto> getTrainDetails(
            @PathVariable("trainNumber") String trainNumber) {

        if (trainNumber == null || trainNumber.isBlank()) {
            throw new BadRequestException("Train number is required");
        }

        return trainSearchService.getTrainDetails(trainNumber.trim())
                .map(ResponseEntity::ok)
                .orElseThrow(() -> new ResourceNotFoundException("Train not found with number: " + trainNumber));
    }
}
