package com.comparehub.service.impl;

import com.comparehub.client.MLServiceClient;
import com.comparehub.dto.MLServiceResponseDto;
import com.comparehub.dto.PricePredictionResponseDto;
import com.comparehub.exception.ResourceNotFoundException;
import com.comparehub.model.ProductPriceHistory;
import com.comparehub.repository.ProductPriceHistoryRepository;
import com.comparehub.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class PricePredictionServiceImpl implements com.comparehub.service.PricePredictionService {

    private final ProductPriceHistoryRepository priceHistoryRepository;
    private final ProductRepository productRepository;
    private final MLServiceClient mlServiceClient;

    @Value("${app.ml.min-history-points:20}")
    private int minHistoryPoints;

    private static final DateTimeFormatter DATE_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd").withZone(ZoneId.systemDefault());

    @Override
    @Transactional(readOnly = true)
    public PricePredictionResponseDto getPricePrediction(Long productId) {
        // 1. Validate product exists
        var product = productRepository.findById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + productId));

        // 2. Fetch ALL real price history (chronological, no period filter)
        //    We use the full history here — not a windowed query — so the ML service
        //    gets the maximum available data for feature engineering.
        List<ProductPriceHistory> history = priceHistoryRepository
                .findByProductIdOrderByRecordedAtAsc(productId);

        // 2a. Filter for genuine history based strictly on structured provenance:
        //     Must have verified live status (isLive == true) and genuine data source (dataSource == "LIVE").
        //     Fails safely for unknown, unverified, or demo provenance.
        List<ProductPriceHistory> genuineHistory = history.stream()
                .filter(this::isGenuineHistoryPoint)
                .toList();

        // 3. Check minimum data requirement BEFORE calling ML service
        if (genuineHistory.size() < minHistoryPoints) {
            log.info("Insufficient genuine price history for product {} ({} points, need {})",
                    productId, genuineHistory.size(), minHistoryPoints);
            return PricePredictionResponseDto.builder()
                    .status("INSUFFICIENT_DATA")
                    .productId(productId)
                    .productName(product.getName())
                    .dataPointsUsed(genuineHistory.size())
                    .message(String.format(
                            "More price history is required before a reliable prediction can be generated. "
                            + "Currently have %d genuine observations; minimum required is %d.",
                            genuineHistory.size(), minHistoryPoints))
                    .build();
        }

        // 4. Map history to price points for ML service
        List<com.comparehub.dto.MLPricePointDto> pricePoints = genuineHistory.stream()
                .map(h -> com.comparehub.dto.MLPricePointDto.builder()
                        .date(DATE_FORMATTER.format(h.getRecordedAt()))
                        .price(h.getPrice().doubleValue())
                        .merchant(h.getMerchant())
                        .build())
                .toList();

        // 5. Call ML service (with Resilience4j circuit breaker via MLServiceClient)
        Optional<MLServiceResponseDto> mlResponseOpt = mlServiceClient.predict(productId, pricePoints);

        // 6. Handle ML service unavailability gracefully
        if (mlResponseOpt.isEmpty()) {
            log.warn("ML service unavailable or circuit open for product {}", productId);
            return PricePredictionResponseDto.builder()
                    .status("TEMPORARILY_UNAVAILABLE")
                    .productId(productId)
                    .productName(product.getName())
                    .message("Price prediction is temporarily unavailable. " +
                             "All other comparison features continue to work normally.")
                    .build();
        }

        MLServiceResponseDto mlResponse = mlResponseOpt.get();
        String rawStatus = mlResponse.getStatus();

        // 7. Handle recognized non-SUCCESS ML statuses explicitly
        if ("INSUFFICIENT_DATA".equalsIgnoreCase(rawStatus)) {
            return buildStatusResponse(
                    "INSUFFICIENT_DATA",
                    productId,
                    product.getName(),
                    mlResponse,
                    mlResponse.getDataPointsUsed() != null ? mlResponse.getDataPointsUsed() : genuineHistory.size(),
                    "More price history is required before a reliable prediction can be generated."
            );
        }

        if ("STALE_DATA".equalsIgnoreCase(rawStatus)) {
            log.info("ML service reported STALE_DATA for product {}", productId);
            return buildStatusResponse(
                    "STALE_DATA",
                    productId,
                    product.getName(),
                    mlResponse,
                    mlResponse.getDataPointsUsed() != null ? mlResponse.getDataPointsUsed() : genuineHistory.size(),
                    "Price history is too old to generate a reliable next-day prediction."
            );
        }

        if ("MODEL_NOT_LOADED".equalsIgnoreCase(rawStatus)) {
            log.warn("ML service reported MODEL_NOT_LOADED for product {}", productId);
            return buildStatusResponse(
                    "MODEL_NOT_LOADED",
                    productId,
                    product.getName(),
                    mlResponse,
                    mlResponse.getDataPointsUsed(),
                    "Prediction model is currently unavailable."
            );
        }

        if ("ERROR".equalsIgnoreCase(rawStatus)) {
            log.warn("ML service reported ERROR for product {}: {}", productId, mlResponse.getMessage());
            return buildStatusResponse(
                    "ERROR",
                    productId,
                    product.getName(),
                    mlResponse,
                    mlResponse.getDataPointsUsed(),
                    "An error occurred while generating the price prediction."
            );
        }

        if (!"SUCCESS".equalsIgnoreCase(rawStatus)) {
            log.warn("ML service returned unrecognized status '{}' for product {}", rawStatus, productId);
            return PricePredictionResponseDto.builder()
                    .status("INVALID_RESPONSE")
                    .productId(productId)
                    .productName(product.getName())
                    .message("Invalid response received from prediction service.")
                    .build();
        }

        // Validate numerical integrity for SUCCESS status
        if (!isValidMLResponse(mlResponse)) {
            log.warn("ML service response failed numerical integrity checks for product {}: {}", productId, mlResponse);
            return PricePredictionResponseDto.builder()
                    .status("INVALID_RESPONSE")
                    .productId(productId)
                    .productName(product.getName())
                    .message("Prediction returned invalid or malformed data.")
                    .build();
        }

        // 8. Map ML response to frontend DTO
        return mapToResponseDto(mlResponse, productId, product.getName());
    }

    private PricePredictionResponseDto buildStatusResponse(
            String normalizedStatus,
            Long productId,
            String productName,
            MLServiceResponseDto mlResponse,
            Integer fallbackDataPointsUsed,
            String defaultMessage) {
        String message = (mlResponse.getMessage() != null && !mlResponse.getMessage().isBlank())
                ? mlResponse.getMessage()
                : defaultMessage;
        return PricePredictionResponseDto.builder()
                .schemaVersion(mlResponse.getSchemaVersion())
                .status(normalizedStatus)
                .productId(productId)
                .productName(productName)
                .dataPointsUsed(fallbackDataPointsUsed)
                .inferenceDurationMs(isValidNonNegativeFinite(mlResponse.getInferenceDurationMs())
                        ? mlResponse.getInferenceDurationMs()
                        : null)
                .message(message)
                .build();
    }

    /**
     * Determines whether a price observation possesses verified structured provenance
     * required for ML price prediction.
     *
     * Rules:
     * - Uses structured metadata: requires isLive == true, dataSource == "LIVE", AND provenance == "VERIFIED_LIVE".
     * - Does NOT rely on merchant-name substring matching.
     * - Fails safely for unknown, unverified, or demo provenance.
     */
    private boolean isGenuineHistoryPoint(ProductPriceHistory h) {
        if (h == null || h.getPrice() == null || h.getPrice().compareTo(BigDecimal.ZERO) <= 0) {
            return false;
        }

        // 1. Structured isLive verification: must be explicitly true
        Boolean isLive = h.getIsLive();
        if (!Boolean.TRUE.equals(isLive)) {
            return false; // Fail safely: unknown or non-live observations rejected
        }

        // 2. Structured dataSource verification: must be explicitly "LIVE"
        String dataSource = h.getDataSource();
        if (dataSource == null || !"LIVE".equalsIgnoreCase(dataSource.trim())) {
            return false; // Fail safely: unknown or non-live data sources rejected
        }

        // 3. Structured provenance verification: must be explicitly "VERIFIED_LIVE"
        String provenance = h.getProvenance();
        if (provenance == null || !"VERIFIED_LIVE".equalsIgnoreCase(provenance.trim())) {
            return false; // Fail safely: unknown, demo, or unverified provenance rejected
        }

        return true;
    }

    private boolean isValidMLResponse(MLServiceResponseDto ml) {
        if (ml.getStatus() == null) return false;
        if ("SUCCESS".equalsIgnoreCase(ml.getStatus())) {
            Double currentPrice = ml.getCurrentPrice();
            Double predictedPrice = ml.getPredictedPrice();
            if (!isPositiveFinite(currentPrice) || !isPositiveFinite(predictedPrice)) return false;
            if (!isOptionalFinite(ml.getPredictedChange())) return false;
            if (!isOptionalFinite(ml.getPredictedChangePercent())) return false;

            Double lower = ml.getPredictionLowerBound();
            Double upper = ml.getPredictionUpperBound();
            Double spread = ml.getPredictionSpread();
            Double durationMs = ml.getInferenceDurationMs();

            if (lower != null && (!Double.isFinite(lower) || lower < 0)) return false;
            if (upper != null && (!Double.isFinite(upper) || upper < 0)) return false;
            if (spread != null && (!Double.isFinite(spread) || spread < 0)) return false;
            if (durationMs != null && (!Double.isFinite(durationMs) || durationMs < 0)) return false;

            if (lower != null && upper != null && lower > upper) return false;
            if (lower != null && predictedPrice < lower) return false;
            if (upper != null && predictedPrice > upper) return false;
        }
        return true;
    }

    private static boolean isPositiveFinite(Double value) {
        return value != null && Double.isFinite(value) && value > 0;
    }

    private static boolean isOptionalFinite(Double value) {
        return value == null || Double.isFinite(value);
    }

    private static boolean isValidNonNegativeFinite(Double value) {
        return value != null && Double.isFinite(value) && value >= 0;
    }

    private PricePredictionResponseDto mapToResponseDto(
            MLServiceResponseDto ml, Long productId, String productName) {

        var builder = PricePredictionResponseDto.builder()
                .schemaVersion(ml.getSchemaVersion())
                .status(ml.getStatus())
                .productId(productId)
                .productName(productName)
                .dataPointsUsed(ml.getDataPointsUsed())
                .message(ml.getMessage())
                .modelName(ml.getModelName())
                .modelVersion(ml.getModelVersion())
                .recommendation(ml.getRecommendation())
                .recommendationReason(ml.getRecommendationReason())
                .predictionSpread(ml.getPredictionSpread())
                .confidenceLevel(ml.getConfidenceLevel())
                .inferenceDurationMs(ml.getInferenceDurationMs());

        if (ml.getCurrentPrice() != null) {
            builder.currentPrice(java.math.BigDecimal.valueOf(ml.getCurrentPrice()));
        }
        if (ml.getPredictedPrice() != null) {
            builder.predictedPrice(java.math.BigDecimal.valueOf(ml.getPredictedPrice()));
        }
        if (ml.getPredictedChange() != null) {
            builder.predictedChange(java.math.BigDecimal.valueOf(ml.getPredictedChange()));
        }
        if (ml.getPredictedChangePercent() != null) {
            builder.predictedChangePercent(ml.getPredictedChangePercent());
        }
        if (ml.getPredictionLowerBound() != null) {
            builder.predictionLowerBound(java.math.BigDecimal.valueOf(ml.getPredictionLowerBound()));
        }
        if (ml.getPredictionUpperBound() != null) {
            builder.predictionUpperBound(java.math.BigDecimal.valueOf(ml.getPredictionUpperBound()));
        }
        if (ml.getLimitations() != null) {
            builder.limitations(List.copyOf(ml.getLimitations()));
        }
        return builder.build();
    }
}
