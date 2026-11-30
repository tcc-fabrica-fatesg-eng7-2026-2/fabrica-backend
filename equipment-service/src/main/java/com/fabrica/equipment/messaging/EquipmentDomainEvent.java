package com.fabrica.equipment.messaging;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record EquipmentDomainEvent(
    UUID eventId,
    EquipmentEventType eventType,
    Instant occurredAt,
    String correlationId,
    String schemaVersion,
    Map<String, Object> payload
) {
    public static final String SCHEMA_VERSION = "1.0";

    public static EquipmentDomainEvent of(EquipmentEventType type, Map<String, Object> payload) {
        return new EquipmentDomainEvent(
            UUID.randomUUID(),
            type,
            Instant.now(),
            UUID.randomUUID().toString(),
            SCHEMA_VERSION,
            payload
        );
    }
}
