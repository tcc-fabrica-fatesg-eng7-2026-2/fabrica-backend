package com.fabrica.notification.messaging;

import com.fabrica.notification.service.DestinatarioSyncService;
import com.fabrica.notification.service.NotificationDispatchService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.UUID;

@Component
public class NotificationEventConsumer {

    private static final Set<String> NOTIFIABLE_SCHEDULING_EVENTS = Set.of(
        "CalibrationDueDetected",
        "CalibrationConcluded"
    );
    private static final Set<String> NOTIFIABLE_INTEGRATION_EVENTS = Set.of(
        "BookingFailed",
        "BookingCancelled",
        "CertificateCollected"
    );

    private final ObjectMapper objectMapper;
    private final DestinatarioSyncService destinatarioSyncService;
    private final NotificationDispatchService dispatchService;

    public NotificationEventConsumer(
        ObjectMapper objectMapper,
        DestinatarioSyncService destinatarioSyncService,
        NotificationDispatchService dispatchService
    ) {
        this.objectMapper = objectMapper;
        this.destinatarioSyncService = destinatarioSyncService;
        this.dispatchService = dispatchService;
    }

    @KafkaListener(topics = "iam.technician.events")
    public void onTechnicianEvent(String rawMessage) throws Exception {
        JsonNode root = objectMapper.readTree(rawMessage);
        destinatarioSyncService.handleTechnicianEvent(
            extractEventId(root),
            root.get("eventType").asText(),
            root.get("payload")
        );
    }

    @KafkaListener(topics = "scheduling.calibration.events")
    public void onSchedulingEvent(String rawMessage) throws Exception {
        JsonNode root = objectMapper.readTree(rawMessage);
        String eventType = root.get("eventType").asText();
        if (NOTIFIABLE_SCHEDULING_EVENTS.contains(eventType)) {
            dispatchService.handleDomainEvent(extractEventId(root), eventType, root.get("payload"));
        }
    }

    @KafkaListener(topics = "integration.calibration.events")
    public void onIntegrationEvent(String rawMessage) throws Exception {
        JsonNode root = objectMapper.readTree(rawMessage);
        String eventType = root.get("eventType").asText();
        if (NOTIFIABLE_INTEGRATION_EVENTS.contains(eventType)) {
            dispatchService.handleDomainEvent(extractEventId(root), eventType, root.get("payload"));
        }
    }

    private UUID extractEventId(JsonNode root) {
        return root.has("eventId") && !root.get("eventId").isNull()
            ? UUID.fromString(root.get("eventId").asText())
            : null;
    }
}
