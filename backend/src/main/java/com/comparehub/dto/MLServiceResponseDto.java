package com.comparehub.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * DTO for deserializing the response from the FastAPI ML service.
 * Matches the canonical next-day prediction contract (schema v1.0).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class MLServiceResponseDto {

    @JsonProperty("schema_version")
    private String schemaVersion;

    @JsonProperty("status")
    private String status;

    @JsonProperty("product_id")
    private Long productId;

    @JsonProperty("current_price")
    private Double currentPrice;

    @JsonProperty("predicted_price")
    private Double predictedPrice;

    @JsonProperty("predicted_change")
    private Double predictedChange;

    @JsonProperty("predicted_change_percent")
    private Double predictedChangePercent;

    @JsonProperty("recommendation")
    private String recommendation;

    @JsonProperty("recommendation_reason")
    private String recommendationReason;

    @JsonProperty("prediction_lower_bound")
    private Double predictionLowerBound;

    @JsonProperty("prediction_upper_bound")
    private Double predictionUpperBound;

    @JsonProperty("prediction_spread")
    private Double predictionSpread;

    @JsonProperty("confidence_level")
    private String confidenceLevel;

    @JsonProperty("limitations")
    private List<String> limitations;

    @JsonProperty("model_name")
    private String modelName;

    @JsonProperty("model_version")
    private String modelVersion;

    @JsonProperty("data_points_used")
    private Integer dataPointsUsed;

    @JsonProperty("inference_duration_ms")
    private Double inferenceDurationMs;

    @JsonProperty("message")
    private String message;

}
