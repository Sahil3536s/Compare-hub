package com.comparehub.dto;

import com.comparehub.model.TrainType;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;

/**
 * A train journey result matching search criteria with class-wise pricing.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TrainSearchResultDto {
    private String trainNumber;
    private String trainName;
    private TrainType trainType;
    private TrainStationDto originStation;
    private TrainStationDto destinationStation;

    @JsonFormat(pattern = "HH:mm")
    private LocalTime departureTime;

    @JsonFormat(pattern = "HH:mm")
    private LocalTime arrivalTime;

    private int durationMinutes;
    private String formattedDuration;
    private int distanceKm;
    private List<String> runsOnDays;
    private boolean operatingOnDate;
    private List<TrainClassFareDto> classes;
    private BigDecimal cheapestFare;
    private String cheapestClass;
    private boolean isFastest;
    private boolean isCheapest;
}
