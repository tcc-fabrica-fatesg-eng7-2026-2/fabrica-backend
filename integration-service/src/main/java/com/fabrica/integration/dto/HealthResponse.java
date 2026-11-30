package com.fabrica.integration.dto;

import java.time.Instant;

public record HealthResponse(
    String status,
    String service,
    Instant timestamp
) {
    public static HealthResponse up() {
        return new HealthResponse("UP", "integration-service", Instant.now());
    }
}
