package com.fabrica.scheduling.messaging;

public enum SchedulingTopic {
    CALIBRATION_COMMANDS("scheduling.calibration.commands"),
    CALIBRATION_EVENTS("scheduling.calibration.events");

    private final String topicName;

    SchedulingTopic(String topicName) {
        this.topicName = topicName;
    }

    public String getTopicName() {
        return topicName;
    }
}
