package com.fabrica.notification.service;

import com.fabrica.notification.domain.DestinatarioSnapshot;
import com.fabrica.notification.domain.EventoProcessado;
import com.fabrica.notification.repository.DestinatarioSnapshotRepository;
import com.fabrica.notification.repository.EventoProcessadoRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Service
public class DestinatarioSyncService {

    private final DestinatarioSnapshotRepository repository;
    private final EventoProcessadoRepository eventoProcessadoRepository;

    public DestinatarioSyncService(
        DestinatarioSnapshotRepository repository,
        EventoProcessadoRepository eventoProcessadoRepository
    ) {
        this.repository = repository;
        this.eventoProcessadoRepository = eventoProcessadoRepository;
    }

    @Transactional
    public void handleTechnicianEvent(UUID eventId, String eventType, JsonNode payload) {
        if (eventId != null && eventoProcessadoRepository.existsById(eventId)) {
            return;
        }
        UUID id = UUID.fromString(payload.get("id").asText());
        Instant incomingUpdatedAt = parseInstantOrNull(payload, "updatedAt");
        var existing = repository.findById(id);
        if (existing.isPresent() && incomingUpdatedAt != null && existing.get().getUpdatedAt() != null
            && incomingUpdatedAt.isBefore(existing.get().getUpdatedAt())) {
            markProcessed(eventId, eventType);
            return;
        }

        DestinatarioSnapshot snap = existing.orElseGet(() -> {
            DestinatarioSnapshot created = new DestinatarioSnapshot();
            created.setId(id);
            return created;
        });
        snap.setNome(payload.get("nome").asText());
        snap.setEmail(textOrNull(payload, "email"));
        snap.setRole(payload.get("role").asText());
        snap.setFilialId(payload.get("filialId").asText());
        snap.setAtivo(payload.get("ativo").asBoolean());
        snap.setUpdatedAt(incomingUpdatedAt != null ? incomingUpdatedAt : Instant.now());
        repository.saveAndFlush(snap);
        markProcessed(eventId, eventType);
    }

    private void markProcessed(UUID eventId, String eventType) {
        if (eventId != null && !eventoProcessadoRepository.existsById(eventId)) {
            eventoProcessadoRepository.saveAndFlush(new EventoProcessado(eventId, eventType, Instant.now()));
        }
    }

    private String textOrNull(JsonNode node, String field) {
        return node.has(field) && !node.get(field).isNull() ? node.get(field).asText() : null;
    }

    private Instant parseInstantOrNull(JsonNode node, String field) {
        String raw = textOrNull(node, field);
        if (raw == null || raw.isBlank()) return null;
        try {
            return Instant.parse(raw);
        } catch (Exception ex) {
            return null;
        }
    }
}
