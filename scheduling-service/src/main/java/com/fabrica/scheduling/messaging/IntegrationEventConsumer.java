package com.fabrica.scheduling.messaging;

import com.fabrica.scheduling.service.SagaOrchestratorService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class IntegrationEventConsumer {

    private final ObjectMapper objectMapper;
    private final SagaOrchestratorService sagaService;

    public IntegrationEventConsumer(ObjectMapper objectMapper, SagaOrchestratorService sagaService) {
        this.objectMapper = objectMapper;
        this.sagaService = sagaService;
    }

    @KafkaListener(topics = "integration.calibration.events")
    public void onIntegrationEvent(String rawMessage) throws Exception {
        JsonNode root = objectMapper.readTree(rawMessage);
        UUID eventId = root.has("eventId") && !root.get("eventId").isNull()
            ? UUID.fromString(root.get("eventId").asText())
            : null;
        sagaService.handleIntegrationEvent(eventId, root.get("eventType").asText(), root.get("payload"));
    }
}
