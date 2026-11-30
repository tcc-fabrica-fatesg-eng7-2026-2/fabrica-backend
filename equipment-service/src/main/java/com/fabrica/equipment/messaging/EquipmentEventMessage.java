package com.fabrica.equipment.messaging;

public record EquipmentEventMessage(
    EquipmentTopic topic,
    String key,
    EquipmentDomainEvent event
) {
}
