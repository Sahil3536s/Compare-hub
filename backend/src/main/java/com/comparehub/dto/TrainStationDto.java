package com.comparehub.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Train station representation for autocomplete, origin, and destination.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TrainStationDto {
    private String code;
    private String name;
    private String cityName;
    private String state;
    private String zone;
    private Double latitude;
    private Double longitude;
    private String displayName;
}
