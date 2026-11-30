package com.fabrica.scheduling.messaging;

import com.fabrica.scheduling.service.SnapshotSyncService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class CqrsSnapshotConsumer {

    private final ObjectMapper objectMapper;
    private final SnapshotSyncService syncService;

    public CqrsSnapshotConsumer(ObjectMapper objectMapper, SnapshotSyncService syncService) {
        this.objectMapper = objectMapper;
        this.syncService = syncService;
    }

    @KafkaListener(topics = "equipment.instrument.events")
    public void onInstrumentEvent(String rawMessage) throws Exception {
        JsonNode root = objectMapper.readTree(rawMessage);
        syncService.handleInstrumentEvent(extractEventId(root), root.get("eventType").asText(), root.get("payload"));
    }

    @KafkaListener(topics = "equipment.department.events")
    public void onDepartmentEvent(String rawMessage) throws Exception {
        JsonNode root = objectMapper.readTree(rawMessage);
        syncService.handleDepartmentEvent(extractEventId(root), root.get("eventType").asText(), root.get("payload"));
    }

    @KafkaListener(topics = "equipment.vendor.events")
    public void onVendorEvent(String rawMessage) throws Exception {
        JsonNode root = objectMapper.readTree(rawMessage);
        syncService.handleVendorEvent(extractEventId(root), root.get("eventType").asText(), root.get("payload"));
    }

    @KafkaListener(topics = "iam.technician.events")
    public void onTechnicianEvent(String rawMessage) throws Exception {
        JsonNode root = objectMapper.readTree(rawMessage);
        syncService.handleTechnicianEvent(extractEventId(root), root.get("eventType").asText(), root.get("payload"));
    }

    @KafkaListener(topics = "equipment.parameter.events")
    public void onParameterEvent(String rawMessage) throws Exception {
        JsonNode root = objectMapper.readTree(rawMessage);
        syncService.handleParameterEvent(extractEventId(root), root.get("eventType").asText(), root.get("payload"));
    }

    private UUID extractEventId(JsonNode root) {
        return root.has("eventId") && !root.get("eventId").isNull()
            ? UUID.fromString(root.get("eventId").asText())
            : null;
    }
}
