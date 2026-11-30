package com.fabrica.integration.messaging;

import com.fabrica.integration.service.CalibrationBookingService;
import com.fabrica.integration.service.ErpAuditService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class SchedulingCommandsConsumer {

    private static final Logger log = LoggerFactory.getLogger(SchedulingCommandsConsumer.class);

    private final ObjectMapper objectMapper;
    private final CalibrationBookingService bookingService;
    private final ErpAuditService erpAuditService;

    public SchedulingCommandsConsumer(
        ObjectMapper objectMapper,
        CalibrationBookingService bookingService,
        ErpAuditService erpAuditService
    ) {
        this.objectMapper = objectMapper;
        this.bookingService = bookingService;
        this.erpAuditService = erpAuditService;
    }

    @KafkaListener(
        topics = "scheduling.calibration.commands",
        groupId = "${spring.kafka.consumer.group-id:integration-service}"
    )
    public void onSchedulingCommand(String rawMessage) {
        try {
            JsonNode root = objectMapper.readTree(rawMessage);
            String eventType = root.path("eventType").asText("");
            UUID eventId = parseUuidOrNull(root.path("eventId").asText(null));
            String correlationId = root.path("correlationId").asText(null);
            JsonNode payload = root.path("payload");

            if ("BookExternalCalibrationCommand".equals(eventType) && !payload.isMissingNode()) {
                bookingService.processBookCommand(eventId, correlationId, payload);
            }
        } catch (Exception ex) {
            log.error("Erro crítico ao processar mensagem em scheduling.calibration.commands: {}", ex.getMessage(), ex);
        }
    }

    @KafkaListener(
        topics = "scheduling.calibration.events",
        groupId = "${spring.kafka.consumer.group-id:integration-service}"
    )
    public void onSchedulingEvent(String rawMessage) {
        try {
            JsonNode root = objectMapper.readTree(rawMessage);
            String eventType = root.path("eventType").asText("");
            UUID eventId = parseUuidOrNull(root.path("eventId").asText(null));
            JsonNode payload = root.path("payload");

            if ("CalibrationConcluded".equals(eventType) && !payload.isMissingNode()) {
                erpAuditService.registerCalibrationConcluded(eventId, payload);
            }
        } catch (Exception ex) {
            log.error("Erro crítico ao processar mensagem em scheduling.calibration.events: {}", ex.getMessage(), ex);
        }
    }

    private UUID parseUuidOrNull(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
