package com.fabrica.scheduling.messaging;

import com.fabrica.scheduling.service.SagaOrchestratorService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class IntegrationEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(IntegrationEventConsumer.class);

    private final ObjectMapper objectMapper;
    private final SagaOrchestratorService sagaService;

    public IntegrationEventConsumer(ObjectMapper objectMapper, SagaOrchestratorService sagaService) {
        this.objectMapper = objectMapper;
        this.sagaService = sagaService;
    }

    @KafkaListener(topics = "integration.calibration.events")
    public void onIntegrationEvent(String rawMessage) {
        try {
            JsonNode root = objectMapper.readTree(rawMessage);
            UUID eventId = root.has("eventId") && !root.get("eventId").isNull()
                ? UUID.fromString(root.get("eventId").asText())
                : null;
            sagaService.handleIntegrationEvent(eventId, root.get("eventType").asText(), root.get("payload"));
        } catch (Exception ex) {
            log.error("Erro crítico ao processar evento de integração da Saga: {}", ex.getMessage(), ex);
        }
    }
}
