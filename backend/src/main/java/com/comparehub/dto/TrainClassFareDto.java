package com.comparehub.dto;

import com.comparehub.model.RailwayClass;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * Class-wise fare, catering details, and schedule availability status.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TrainClassFareDto {
    private RailwayClass railwayClass;
    private String classCode;
    private String className;
    private BigDecimal baseFare;
    private boolean cateringIncluded;
    /**
     * Estimated availability benchmark (e.g., "SCHEDULE_ESTIMATE", "AVAILABLE", "NOT_OFFERED").
     * Avoids claiming live confirmed seat counts without official IRCTC confirmation.
     */
    private String availabilityStatus;
    private String quota;
}
