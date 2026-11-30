package com.fabrica.scheduling.messaging;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record SagaEnvelope(
    UUID eventId,
    String eventType,
    Instant occurredAt,
    String correlationId,
    String schemaVersion,
    Map<String, Object> payload
) {
    public static final String SCHEMA_VERSION = "1.0";

    public static SagaEnvelope of(String eventType, Map<String, Object> payload) {
        return new SagaEnvelope(
            UUID.randomUUID(),
            eventType,
            Instant.now(),
            UUID.randomUUID().toString(),
            SCHEMA_VERSION,
            payload
        );
    }
}
