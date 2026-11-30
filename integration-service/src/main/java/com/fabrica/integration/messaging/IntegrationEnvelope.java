package com.fabrica.integration.messaging;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record IntegrationEnvelope(
    UUID eventId,
    String eventType,
    Instant occurredAt,
    String correlationId,
    String schemaVersion,
    Map<String, Object> payload
) {
    public static IntegrationEnvelope of(String eventType, String correlationId, Map<String, Object> payload) {
        String effectiveCorrelation = (correlationId != null && !correlationId.isBlank())
            ? correlationId
            : UUID.randomUUID().toString();
        return new IntegrationEnvelope(
            UUID.randomUUID(),
            eventType,
            Instant.now(),
            effectiveCorrelation,
            "1.0",
            payload
        );
    }
}
