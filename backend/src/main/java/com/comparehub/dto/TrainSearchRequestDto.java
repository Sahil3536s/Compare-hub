package com.comparehub.dto;

import com.comparehub.model.RailwayClass;
import com.comparehub.model.TrainType;
import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Request payload for searching trains between two stations.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TrainSearchRequestDto {

    private Long userId;

    @NotBlank(message = "Origin station code is required")
    private String fromStation;

    @NotBlank(message = "Destination station code is required")
    private String toStation;

    @NotNull(message = "Journey date is required")
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate journeyDate;

    private RailwayClass travelClass;
    private TrainType trainType;

    @Builder.Default
    private String sortBy = "cheapest"; // "cheapest", "fastest", "departure", "best"

    private Integer maxDurationMinutes;
    private BigDecimal maxPrice;
}
