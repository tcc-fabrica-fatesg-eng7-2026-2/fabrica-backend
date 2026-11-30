package com.fabrica.integration.messaging;

public enum IntegrationTopic {
    SCHEDULING_COMMANDS("scheduling.calibration.commands"),
    SCHEDULING_EVENTS("scheduling.calibration.events"),
    INTEGRATION_EVENTS("integration.calibration.events"),
    INTEGRATION_DLQ("integration.calibration.dlq");

    private final String topicName;

    IntegrationTopic(String topicName) {
        this.topicName = topicName;
    }

    public String getTopicName() {
        return topicName;
    }
}
