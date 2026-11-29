package com.comparehub.dto;

import com.comparehub.model.RailwayClass;
import com.comparehub.model.TrainType;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalTime;
import java.util.List;

/**
 * Detailed train timetable, route halts, amenities, and available classes.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TrainDetailsDto {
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
    private List<TrainScheduleStopDto> stops;
    private List<RailwayClass> classesOffered;
    private boolean pantryCarAvailable;
    private boolean cateringAvailable;
    private DataSourceDto dataSource;
}
