package com.fabrica.scheduling.messaging;

public record SagaMessage(
    SchedulingTopic topic,
    String key,
    SagaEnvelope envelope
) {
}
