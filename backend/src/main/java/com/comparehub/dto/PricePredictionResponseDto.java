package com.comparehub.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * DTO returned by Spring Boot to the React frontend for ML price prediction.
 * Fields align with the canonical FastAPI next-day prediction contract (schema v1.0).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class PricePredictionResponseDto {

    /** Contract schema version (e.g., "1.0") */
    private String schemaVersion;

    /** Status of the prediction: SUCCESS, INSUFFICIENT_DATA, STALE_DATA, MODEL_NOT_LOADED, TEMPORARILY_UNAVAILABLE, INVALID_RESPONSE, ERROR */
    private String status;

    private Long productId;
    private String productName;

    /** Current price at time of request */
    private java.math.BigDecimal currentPrice;

    /** Predicted price for the next day */
    private java.math.BigDecimal predictedPrice;

    /** Absolute change from current price to predicted next‑day price */
    private java.math.BigDecimal predictedChange;

    /** Percentage change (e.g., 1.06) */
    private Double predictedChangePercent;

    /** Ensemble tree-disagreement lower bound (not a calibrated confidence interval) */
    private java.math.BigDecimal predictionLowerBound;

    /** Ensemble tree-disagreement upper bound (not a calibrated confidence interval) */
    private java.math.BigDecimal predictionUpperBound;

    /** Observed standard deviation across Random Forest trees */
    private Double predictionSpread;

    /** Ordinal confidence level: HIGH, MEDIUM, or LOW */
    private String confidenceLevel;

    /** Transparent model scope and limitations */
    private List<String> limitations;

    /** BUY_NOW, WAIT, or HOLD */
    private String recommendation;

    /** Human‑readable reason for the recommendation */
    private String recommendationReason;

    /** Deterministic deal quality (statistical, not ML) */
    private String dealQuality;

    /** Model metadata */
    private String modelName;
    private String modelVersion;

    /** Number of real price‑history observations used */
    private Integer dataPointsUsed;

    /** FastAPI inference execution duration in milliseconds */
    private Double inferenceDurationMs;

    /** Optional informational message (e.g., insufficient data or stale history) */
    private String message;
}
