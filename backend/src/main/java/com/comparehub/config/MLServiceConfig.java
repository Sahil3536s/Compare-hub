package com.comparehub.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

/**
 * Configuration properties for the external ML price‑prediction service.
 * The URL is injected from an environment variable or Docker secret.
 */
@Configuration
public class MLServiceConfig {

    /**
     * Base URL of the FastAPI service, e.g. "http://ml-service:8000".
     * Falls back to app.ml.service-url (which reads ML_SERVICE_URL) and localhost for local dev.
     */
    @Value("${ml.service.url:${app.ml.service-url:http://localhost:8000}}")
    private String baseUrl;

    public String getBaseUrl() {
        return baseUrl;
    }
}
