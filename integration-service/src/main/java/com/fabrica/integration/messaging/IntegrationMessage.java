package com.fabrica.integration.messaging;

public record IntegrationMessage(
    IntegrationTopic topic,
    String key,
    IntegrationEnvelope envelope
) {
}
