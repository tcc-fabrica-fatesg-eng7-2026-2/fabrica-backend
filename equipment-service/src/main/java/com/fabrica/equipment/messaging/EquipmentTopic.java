package com.fabrica.equipment.messaging;

public enum EquipmentTopic {
    INSTRUMENTS("equipment.instrument.events"),
    DEPARTMENTS("equipment.department.events"),
    VENDORS("equipment.vendor.events"),
    TENANTS("equipment.tenant.events"),
    PARAMETERS("equipment.parameter.events");

    private final String topicName;

    EquipmentTopic(String topicName) {
        this.topicName = topicName;
    }

    public String getTopicName() {
        return topicName;
    }
}
