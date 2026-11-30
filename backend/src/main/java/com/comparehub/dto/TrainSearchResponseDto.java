package com.comparehub.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Complete train search response including results, aggregations, and data provenance.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TrainSearchResponseDto {
    private TrainStationDto fromStation;
    private TrainStationDto toStation;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate journeyDate;

    private int totalTrainsFound;
    private BigDecimal cheapestPrice;
    private String cheapestClass;
    private int fastestDurationMinutes;
    private List<TrainSearchResultDto> trains;
    private List<String> alternativeSuggestions;
    private DataSourceDto dataSource;
}
