package com.fabrica.integration.messaging;

import com.fabrica.integration.service.CalibrationBookingService;
import com.fabrica.integration.service.ErpAuditService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class SchedulingCommandsConsumer {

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
    public void onSchedulingCommand(String rawMessage) throws Exception {
        JsonNode root = objectMapper.readTree(rawMessage);
        String eventType = root.path("eventType").asText("");
        UUID eventId = parseUuidOrNull(root.path("eventId").asText(null));
        String correlationId = root.path("correlationId").asText(null);
        JsonNode payload = root.path("payload");

        if ("BookExternalCalibrationCommand".equals(eventType) && !payload.isMissingNode()) {
            bookingService.processBookCommand(eventId, correlationId, payload);
        } else if ("CancelExternalCalibrationCommand".equals(eventType) && !payload.isMissingNode()) {
            bookingService.handleCancelCommand(eventId, correlationId, payload);
        }
    }

    @KafkaListener(
        topics = "scheduling.calibration.events",
        groupId = "${spring.kafka.consumer.group-id:integration-service}"
    )
    public void onSchedulingEvent(String rawMessage) throws Exception {
        JsonNode root = objectMapper.readTree(rawMessage);
        String eventType = root.path("eventType").asText("");
        UUID eventId = parseUuidOrNull(root.path("eventId").asText(null));
        JsonNode payload = root.path("payload");

        if ("CalibrationConcluded".equals(eventType) && !payload.isMissingNode()) {
            erpAuditService.registerCalibrationConcluded(eventId, payload);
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
