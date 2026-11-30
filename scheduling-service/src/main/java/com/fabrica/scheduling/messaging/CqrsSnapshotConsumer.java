package com.fabrica.scheduling.messaging;

import com.fabrica.scheduling.service.SnapshotSyncService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class CqrsSnapshotConsumer {

    private static final Logger log = LoggerFactory.getLogger(CqrsSnapshotConsumer.class);

    private final ObjectMapper objectMapper;
    private final SnapshotSyncService syncService;

    public CqrsSnapshotConsumer(ObjectMapper objectMapper, SnapshotSyncService syncService) {
        this.objectMapper = objectMapper;
        this.syncService = syncService;
    }

    @KafkaListener(topics = "equipment.instrument.events")
    public void onInstrumentEvent(String rawMessage) {
        try {
            JsonNode root = objectMapper.readTree(rawMessage);
            syncService.handleInstrumentEvent(extractEventId(root), root.get("eventType").asText(), root.get("payload"));
        } catch (Exception ex) {
            log.error("Erro crítico ao processar evento CQRS de instrumento: {}", ex.getMessage(), ex);
        }
    }

    @KafkaListener(topics = "equipment.department.events")
    public void onDepartmentEvent(String rawMessage) {
        try {
            JsonNode root = objectMapper.readTree(rawMessage);
            syncService.handleDepartmentEvent(extractEventId(root), root.get("eventType").asText(), root.get("payload"));
        } catch (Exception ex) {
            log.error("Erro crítico ao processar evento CQRS de departamento: {}", ex.getMessage(), ex);
        }
    }

    @KafkaListener(topics = "equipment.vendor.events")
    public void onVendorEvent(String rawMessage) {
        try {
            JsonNode root = objectMapper.readTree(rawMessage);
            syncService.handleVendorEvent(extractEventId(root), root.get("eventType").asText(), root.get("payload"));
        } catch (Exception ex) {
            log.error("Erro crítico ao processar evento CQRS de terceirizada: {}", ex.getMessage(), ex);
        }
    }

    @KafkaListener(topics = "iam.technician.events")
    public void onTechnicianEvent(String rawMessage) {
        try {
            JsonNode root = objectMapper.readTree(rawMessage);
            syncService.handleTechnicianEvent(extractEventId(root), root.get("eventType").asText(), root.get("payload"));
        } catch (Exception ex) {
            log.error("Erro crítico ao processar evento CQRS de instrumentador: {}", ex.getMessage(), ex);
        }
    }

    private UUID extractEventId(JsonNode root) {
        return root.has("eventId") && !root.get("eventId").isNull()
            ? UUID.fromString(root.get("eventId").asText())
            : null;
    }
}
