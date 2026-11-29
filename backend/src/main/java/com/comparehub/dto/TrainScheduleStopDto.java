package com.comparehub.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalTime;

/**
 * Route stop details for a train timetable.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TrainScheduleStopDto {
    private int stopSequence;
    private String stationCode;
    private String stationName;

    @JsonFormat(pattern = "HH:mm")
    private LocalTime arrivalTime;

    @JsonFormat(pattern = "HH:mm")
    private LocalTime departureTime;

    private int haltMinutes;
    private int distanceFromOriginKm;
    private int dayCount;
}
