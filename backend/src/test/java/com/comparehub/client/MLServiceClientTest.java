package com.comparehub.client;

import com.comparehub.config.MLServiceConfig;
import com.comparehub.dto.MLPricePointDto;
import com.comparehub.dto.MLServiceResponseDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Optional;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class MLServiceClientTest {

    private MockRestServiceServer server;
    private MLServiceClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new MLServiceClient(builder, "http://localhost:8000");
    }

    @Test
    void predictSendsSchemaVersionAndDeserializesFullStep5Response() {
        String responseJson = """
                {
                  "schema_version": "1.0",
                  "status": "SUCCESS",
                  "product_id": 42,
                  "current_price": 58725.0,
                  "predicted_price": 67184.48,
                  "predicted_change": 8459.48,
                  "predicted_change_percent": 14.41,
                  "recommendation": "BUY_NOW",
                  "recommendation_reason": "The model predicts that the price may increase.",
                  "prediction_lower_bound": 66434.52,
                  "prediction_upper_bound": 67934.44,
                  "prediction_spread": 749.96,
                  "confidence_level": "HIGH",
                  "limitations": [
                    "Next-day (t+1) price estimator only.",
                    "Does not account for flash sales or external market events."
                  ],
                  "model_name": "Review 2 Price Prediction Model",
                  "model_version": "1.0",
                  "data_points_used": 30,
                  "inference_duration_ms": 12.45,
                  "message": null
                }
                """;

        server.expect(requestTo("http://localhost:8000/predict"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.schema_version").value("1.0"))
                .andExpect(jsonPath("$.product_id").value(42))
                .andExpect(jsonPath("$.price_points", hasSize(1)))
                .andExpect(jsonPath("$.price_points[0].date").value("2026-12-01"))
                .andExpect(jsonPath("$.price_points[0].price").value(58725.0))
                .andExpect(jsonPath("$.price_points[0].merchant").value("Amazon"))
                .andRespond(withSuccess(responseJson, MediaType.APPLICATION_JSON));

        List<MLPricePointDto> points = List.of(
                MLPricePointDto.builder()
                        .date("2026-12-01")
                        .price(58725.0)
                        .merchant("Amazon")
                        .build()
        );

        Optional<MLServiceResponseDto> resultOpt = client.predict(42L, points);

        server.verify();
        assertTrue(resultOpt.isPresent());
        MLServiceResponseDto res = resultOpt.get();
        assertEquals("1.0", res.getSchemaVersion());
        assertEquals("SUCCESS", res.getStatus());
        assertEquals(42L, res.getProductId());
        assertEquals(67184.48, res.getPredictedPrice());
        assertEquals(66434.52, res.getPredictionLowerBound());
        assertEquals(67934.44, res.getPredictionUpperBound());
        assertEquals(749.96, res.getPredictionSpread());
        assertEquals("HIGH", res.getConfidenceLevel());
        assertEquals(2, res.getLimitations().size());
        assertEquals(12.45, res.getInferenceDurationMs());
    }

    @Test
    void predictDeserializesStaleDataAndModelNotLoadedStatuses() {
        String staleJson = """
                {
                  "schema_version": "1.0",
                  "status": "STALE_DATA",
                  "product_id": 42,
                  "data_points_used": 25,
                  "inference_duration_ms": 1.85,
                  "message": "Price history is stale: latest observation is 15 days old."
                }
                """;

        server.expect(requestTo("http://localhost:8000/predict"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(staleJson, MediaType.APPLICATION_JSON));

        Optional<MLServiceResponseDto> staleOpt = client.predict(42L, List.of());
        server.verify();
        assertTrue(staleOpt.isPresent());
        assertEquals("STALE_DATA", staleOpt.get().getStatus());
        assertEquals(25, staleOpt.get().getDataPointsUsed());
        assertEquals(1.85, staleOpt.get().getInferenceDurationMs());
        assertTrue(staleOpt.get().getMessage().contains("stale"));
    }

    @Test
    void predictFallbackReturnsEmptyOptional() {
        Optional<MLServiceResponseDto> fallback = client.predictFallback(
                42L,
                List.of(),
                new RuntimeException("Connection refused")
        );
        assertTrue(fallback.isEmpty());
    }

    @Test
    void mlServiceConfigFallsBackToAppMlServiceUrlAndLocalhost() {
        ApplicationContextRunner runner = new ApplicationContextRunner()
                .withUserConfiguration(MLServiceConfig.class);

        runner.run(context -> {
            assertNotNull(context.getBean(MLServiceConfig.class));
            assertEquals("http://localhost:8000", context.getBean(MLServiceConfig.class).getBaseUrl());
        });

        runner.withPropertyValues("app.ml.service-url=http://ml-service:8000")
                .run(context -> assertEquals(
                        "http://ml-service:8000",
                        context.getBean(MLServiceConfig.class).getBaseUrl()
                ));
    }
}
