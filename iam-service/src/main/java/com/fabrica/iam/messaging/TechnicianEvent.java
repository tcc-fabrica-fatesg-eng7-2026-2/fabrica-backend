package com.fabrica.iam.messaging;

import java.time.Instant;
import java.util.UUID;

public record TechnicianEvent(
    UUID eventId,
    TechnicianEventType eventType,
    Instant occurredAt,
    String correlationId,
    String schemaVersion,
    TechnicianEventPayload payload
) {
    public static final String SCHEMA_VERSION = "1.0";

    public static TechnicianEvent of(TechnicianEventType type, TechnicianEventPayload payload, String correlationId) {
        return new TechnicianEvent(
            UUID.randomUUID(),
            type,
            Instant.now(),
            correlationId != null && !correlationId.isBlank() ? correlationId : UUID.randomUUID().toString(),
            SCHEMA_VERSION,
            payload
        );
    }
}
