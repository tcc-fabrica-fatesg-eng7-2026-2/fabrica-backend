package com.fabrica.scheduling.service;

import com.fabrica.scheduling.domain.DepartamentoSnapshot;
import com.fabrica.scheduling.domain.EventoProcessado;
import com.fabrica.scheduling.domain.InstrumentadorSnapshot;
import com.fabrica.scheduling.domain.InstrumentoSnapshot;
import com.fabrica.scheduling.domain.ParametroSnapshot;
import com.fabrica.scheduling.domain.TerceirizadaSnapshot;
import com.fabrica.scheduling.repository.DepartamentoSnapshotRepository;
import com.fabrica.scheduling.repository.EventoProcessadoRepository;
import com.fabrica.scheduling.repository.InstrumentadorSnapshotRepository;
import com.fabrica.scheduling.repository.InstrumentoSnapshotRepository;
import com.fabrica.scheduling.repository.ParametroSnapshotRepository;
import com.fabrica.scheduling.repository.TerceirizadaSnapshotRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Service
public class SnapshotSyncService {

    private final InstrumentoSnapshotRepository instrumentoRepository;
    private final DepartamentoSnapshotRepository departamentoRepository;
    private final TerceirizadaSnapshotRepository terceirizadaRepository;
    private final InstrumentadorSnapshotRepository instrumentadorRepository;
    private final ParametroSnapshotRepository parametroRepository;
    private final EventoProcessadoRepository eventoProcessadoRepository;

    public SnapshotSyncService(
        InstrumentoSnapshotRepository instrumentoRepository,
        DepartamentoSnapshotRepository departamentoRepository,
        TerceirizadaSnapshotRepository terceirizadaRepository,
        InstrumentadorSnapshotRepository instrumentadorRepository,
        ParametroSnapshotRepository parametroRepository,
        EventoProcessadoRepository eventoProcessadoRepository
    ) {
        this.instrumentoRepository = instrumentoRepository;
        this.departamentoRepository = departamentoRepository;
        this.terceirizadaRepository = terceirizadaRepository;
        this.instrumentadorRepository = instrumentadorRepository;
        this.parametroRepository = parametroRepository;
        this.eventoProcessadoRepository = eventoProcessadoRepository;
    }

    @Transactional
    public void handleInstrumentEvent(UUID eventId, String eventType, JsonNode payload) {
        if (alreadyProcessed(eventId)) return;

        UUID id = UUID.fromString(payload.get("id").asText());
        Instant incomingUpdatedAt = parseInstantOrNull(payload, "updatedAt");
        var existing = instrumentoRepository.findById(id);
        if (existing.isPresent() && isStaleEvent(incomingUpdatedAt, existing.get().getUpdatedAt())) {
            markProcessed(eventId, eventType);
            return;
        }
        InstrumentoSnapshot snap = existing.orElseGet(() -> {
            InstrumentoSnapshot created = new InstrumentoSnapshot();
            created.setId(id);
            return created;
        });

        snap.setFilialId(UUID.fromString(payload.get("filialId").asText()));
        snap.setDepartamentoId(UUID.fromString(payload.get("departamentoId").asText()));
        snap.setDepartamentoNome(textOrNull(payload, "departamentoNome"));
        String vendorStr = textOrNull(payload, "terceirizadaPadraoId");
        snap.setTerceirizadaPadraoId(vendorStr != null ? UUID.fromString(vendorStr) : null);
        snap.setTag(payload.get("tag").asText());
        snap.setNome(payload.get("nome").asText());
        snap.setLocalizacao(textOrNull(payload, "localizacao"));
        snap.setUnidadeMedida(textOrNull(payload, "unidadeMedida"));
        snap.setClassificacao(textOrNull(payload, "classificacao"));
        if (payload.has("equipamentoCritico") && !payload.get("equipamentoCritico").isNull()) {
            snap.setEquipamentoCritico(payload.get("equipamentoCritico").asBoolean());
        }
        snap.setFrequencia(textOrNull(payload, "frequencia"));
        if (payload.has("periodicidadeDias") && !payload.get("periodicidadeDias").isNull()) {
            snap.setPeriodicidadeDias(payload.get("periodicidadeDias").asInt());
        }
        if (payload.has("agendamentoAutomatico") && !payload.get("agendamentoAutomatico").isNull()) {
            snap.setAgendamentoAutomatico(payload.get("agendamentoAutomatico").asBoolean());
        }
        snap.setAtivo(payload.get("ativo").asBoolean());
        // Cronograma inicial vindo de importação em lote (não sobrescreve histórico já gerido)
        LocalDate importedUltima = parseDateOrNull(payload, "dataUltimaCalibracao");
        if (importedUltima != null && snap.getDataUltimaCalibracao() == null) {
            snap.setDataUltimaCalibracao(importedUltima);
        }
        LocalDate importedProxima = parseDateOrNull(payload, "dataProximaCalibracao");
        if (importedProxima != null && snap.getDataProximaCalibracao() == null) {
            snap.setDataProximaCalibracao(importedProxima);
        } else if (importedUltima != null && snap.getDataProximaCalibracao() == null) {
            int per = snap.getPeriodicidadeDias() != null ? snap.getPeriodicidadeDias() : 365;
            snap.setDataProximaCalibracao(importedUltima.plusDays(per));
        }
        String importedCert = textOrNull(payload, "ultimoNumeroCertificado");
        if (importedCert != null && !importedCert.isBlank() && snap.getUltimoNumeroCertificado() == null) {
            snap.setUltimoNumeroCertificado(importedCert);
        }
        snap.setUpdatedAt(incomingUpdatedAt != null ? incomingUpdatedAt : Instant.now());

        instrumentoRepository.saveAndFlush(snap);
        markProcessed(eventId, eventType);
    }

    @Transactional
    public void handleDepartmentEvent(UUID eventId, String eventType, JsonNode payload) {
        if (alreadyProcessed(eventId)) return;

        UUID id = UUID.fromString(payload.get("id").asText());
        Instant incomingUpdatedAt = parseInstantOrNull(payload, "updatedAt");
        var existing = departamentoRepository.findById(id);
        if (existing.isPresent() && isStaleEvent(incomingUpdatedAt, existing.get().getUpdatedAt())) {
            markProcessed(eventId, eventType);
            return;
        }
        DepartamentoSnapshot snap = existing.orElseGet(() -> {
            DepartamentoSnapshot created = new DepartamentoSnapshot();
            created.setId(id);
            return created;
        });
        snap.setFilialId(UUID.fromString(payload.get("filialId").asText()));
        snap.setNome(payload.get("nome").asText());
        snap.setAtivo(payload.get("ativo").asBoolean());
        snap.setUpdatedAt(incomingUpdatedAt != null ? incomingUpdatedAt : Instant.now());

        departamentoRepository.saveAndFlush(snap);
        markProcessed(eventId, eventType);
    }

    @Transactional
    public void handleVendorEvent(UUID eventId, String eventType, JsonNode payload) {
        if (alreadyProcessed(eventId)) return;

        UUID id = UUID.fromString(payload.get("id").asText());
        Instant incomingUpdatedAt = parseInstantOrNull(payload, "updatedAt");
        var existing = terceirizadaRepository.findById(id);
        if (existing.isPresent() && isStaleEvent(incomingUpdatedAt, existing.get().getUpdatedAt())) {
            markProcessed(eventId, eventType);
            return;
        }
        TerceirizadaSnapshot snap = existing.orElseGet(() -> {
            TerceirizadaSnapshot created = new TerceirizadaSnapshot();
            created.setId(id);
            return created;
        });
        snap.setNome(payload.get("nome").asText());
        snap.setCnpj(textOrNull(payload, "cnpj"));
        snap.setCodigoExterno(textOrNull(payload, "codigoExterno"));
        snap.setAtivo(payload.get("ativo").asBoolean());
        snap.setUpdatedAt(incomingUpdatedAt != null ? incomingUpdatedAt : Instant.now());

        terceirizadaRepository.saveAndFlush(snap);
        markProcessed(eventId, eventType);
    }

    @Transactional
    public void handleTechnicianEvent(UUID eventId, String eventType, JsonNode payload) {
        if (alreadyProcessed(eventId)) return;

        UUID id = UUID.fromString(payload.get("id").asText());
        Instant incomingUpdatedAt = parseInstantOrNull(payload, "updatedAt");
        var existing = instrumentadorRepository.findById(id);
        if (existing.isPresent() && isStaleEvent(incomingUpdatedAt, existing.get().getUpdatedAt())) {
            markProcessed(eventId, eventType);
            return;
        }
        InstrumentadorSnapshot snap = existing.orElseGet(() -> {
            InstrumentadorSnapshot created = new InstrumentadorSnapshot();
            created.setId(id);
            return created;
        });
        snap.setNome(payload.get("nome").asText());
        snap.setMatricula(textOrNull(payload, "matricula"));
        snap.setEmail(textOrNull(payload, "email"));
        snap.setLogin(payload.get("login").asText());
        snap.setRole(payload.get("role").asText());
        snap.setFilialId(payload.get("filialId").asText());
        snap.setAtivo(payload.get("ativo").asBoolean());
        snap.setUpdatedAt(incomingUpdatedAt != null ? incomingUpdatedAt : Instant.now());

        instrumentadorRepository.saveAndFlush(snap);
        markProcessed(eventId, eventType);
    }

    @Transactional
    public void handleParameterEvent(UUID eventId, String eventType, JsonNode payload) {
        if (alreadyProcessed(eventId)) return;

        String chave = textOrNull(payload, "chave");
        String valor = textOrNull(payload, "valor");
        if (chave == null || valor == null) {
            markProcessed(eventId, eventType);
            return;
        }
        String rawFilial = textOrNull(payload, "filialId");
        String normalizedFilial = (rawFilial == null || rawFilial.isBlank() || "-1".equals(rawFilial.trim()))
            ? ParametroSnapshot.GLOBAL_FILIAL
            : rawFilial.trim();
        String id = ParametroSnapshot.buildId(chave, normalizedFilial);
        Instant incomingUpdatedAt = parseInstantOrNull(payload, "updatedAt");

        var existing = parametroRepository.findById(id);
        if (existing.isPresent() && isStaleEvent(incomingUpdatedAt, existing.get().getUpdatedAt())) {
            markProcessed(eventId, eventType);
            return;
        }
        ParametroSnapshot snap = existing.orElseGet(() -> {
            ParametroSnapshot created = new ParametroSnapshot();
            created.setId(id);
            created.setChave(chave.trim());
            created.setFilialId(normalizedFilial);
            return created;
        });
        snap.setValor(valor.trim());
        snap.setUpdatedAt(incomingUpdatedAt != null ? incomingUpdatedAt : Instant.now());
        parametroRepository.saveAndFlush(snap);
        markProcessed(eventId, eventType);
    }

    private LocalDate parseDateOrNull(JsonNode node, String field) {
        String raw = textOrNull(node, field);
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(raw.length() >= 10 ? raw.substring(0, 10) : raw);
        } catch (Exception ex) {
            return null;
        }
    }

    private boolean isStaleEvent(Instant incoming, Instant current) {
        return incoming != null && current != null && incoming.isBefore(current);
    }

    private Instant parseInstantOrNull(JsonNode node, String field) {
        String raw = textOrNull(node, field);
        if (raw == null) {
            return null;
        }
        try {
            return Instant.parse(raw);
        } catch (Exception ex) {
            return null;
        }
    }

    private boolean alreadyProcessed(UUID eventId) {
        return eventId != null && eventoProcessadoRepository.existsById(eventId);
    }

    private void markProcessed(UUID eventId, String eventType) {
        if (eventId != null) {
            eventoProcessadoRepository.saveAndFlush(new EventoProcessado(eventId, eventType, Instant.now()));
        }
    }

    private String textOrNull(JsonNode node, String field) {
        return node.has(field) && !node.get(field).isNull() ? node.get(field).asText() : null;
    }
}
