package com.fabrica.scheduling.service;

import com.fabrica.scheduling.domain.AgendamentoCalibracao;
import com.fabrica.scheduling.domain.InstrumentoSnapshot;
import com.fabrica.scheduling.domain.StatusAgendamento;
import com.fabrica.scheduling.domain.TerceirizadaSnapshot;
import com.fabrica.scheduling.domain.TipoOrigemAgendamento;
import com.fabrica.scheduling.dto.AgendamentoResponse;
import com.fabrica.scheduling.dto.AprovarAgendamentoRequest;
import com.fabrica.scheduling.dto.CancelarAgendamentoRequest;
import com.fabrica.scheduling.dto.CreateAgendamentoRequest;
import com.fabrica.scheduling.dto.PageResponse;
import com.fabrica.scheduling.exception.AccessScopeDeniedException;
import com.fabrica.scheduling.exception.BusinessRuleViolationException;
import com.fabrica.scheduling.exception.ResourceNotFoundException;
import com.fabrica.scheduling.messaging.SagaEnvelope;
import com.fabrica.scheduling.messaging.SagaMessage;
import com.fabrica.scheduling.messaging.SchedulingTopic;
import com.fabrica.scheduling.repository.AgendamentoCalibracaoRepository;
import com.fabrica.scheduling.repository.InstrumentoSnapshotRepository;
import com.fabrica.scheduling.repository.TerceirizadaSnapshotRepository;
import com.fabrica.scheduling.security.AuthenticatedActor;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.persistence.criteria.Predicate;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class AgendamentoService {

    public static final List<StatusAgendamento> TERMINAL_STATUSES = List.of(
        StatusAgendamento.CONCLUIDO, StatusAgendamento.CANCELADO
    );

    private final AgendamentoCalibracaoRepository repository;
    private final InstrumentoSnapshotRepository instrumentoRepository;
    private final TerceirizadaSnapshotRepository terceirizadaRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final MeterRegistry meterRegistry;

    public AgendamentoService(
        AgendamentoCalibracaoRepository repository,
        InstrumentoSnapshotRepository instrumentoRepository,
        TerceirizadaSnapshotRepository terceirizadaRepository,
        ApplicationEventPublisher eventPublisher,
        MeterRegistry meterRegistry
    ) {
        this.repository = repository;
        this.instrumentoRepository = instrumentoRepository;
        this.terceirizadaRepository = terceirizadaRepository;
        this.eventPublisher = eventPublisher;
        this.meterRegistry = meterRegistry;
    }

    @Transactional
    public AgendamentoResponse create(CreateAgendamentoRequest request, AuthenticatedActor actor) {
        InstrumentoSnapshot inst = instrumentoRepository.findById(request.instrumentoId())
            .orElseThrow(() -> new ResourceNotFoundException("Instrumento não encontrado nos snapshots."));
        if (!actor.canAccessFilial(inst.getFilialId())) {
            throw new AccessScopeDeniedException("Abertura de agendamento fora da filial autorizada.");
        }
        if (!inst.isAtivo()) {
            throw new BusinessRuleViolationException("Não é permitido agendar calibração para instrumento inativo.");
        }
        if (repository.existsByInstrumentoIdAndStatusNotIn(inst.getId(), TERMINAL_STATUSES)) {
            throw new BusinessRuleViolationException("Já existe um agendamento em andamento para este instrumento.");
        }

        UUID vendorId = request.terceirizadaId() != null ? request.terceirizadaId() : inst.getTerceirizadaPadraoId();
        boolean sendNow = Boolean.TRUE.equals(request.enviarImediatamente());
        if (sendNow && vendorId == null) {
            throw new BusinessRuleViolationException("terceirizadaId", "Empresa terceirizada é obrigatória para envio imediato.");
        }

        AgendamentoCalibracao ag = new AgendamentoCalibracao();
        ag.setFilialId(inst.getFilialId());
        ag.setInstrumentoId(inst.getId());
        ag.setTerceirizadaId(vendorId);
        ag.setTipoOrigem(TipoOrigemAgendamento.MANUAL);
        ag.setDataPrevista(request.dataPrevista());
        ag.setObservacao(request.observacao());

        if (sendNow) {
            ag.setStatus(StatusAgendamento.SOLICITACAO_ENVIADA);
            ag.setAprovadoPorInstrumentadorId(actor.parsedUserIdOrNull());
            ag.setAprovadoEm(Instant.now());
        } else {
            ag.setStatus(StatusAgendamento.PENDENTE_APROVACAO);
        }

        AgendamentoCalibracao saved = repository.saveAndFlush(ag);
        meterRegistry.counter(
            "fabrica.calibration.bookings.dispatched",
            "origin", saved.getTipoOrigem().name(),
            "status", saved.getStatus().name()
        ).increment();
        if (sendNow) {
            publishBookCommand(saved, inst);
        }
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public PageResponse<AgendamentoResponse> list(
        UUID filialId,
        UUID instrumentoId,
        StatusAgendamento status,
        int page,
        int size,
        AuthenticatedActor actor
    ) {
        UUID effectiveFilial = resolveFilialScope(filialId, actor);
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);

        Specification<AgendamentoCalibracao> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (effectiveFilial != null) {
                predicates.add(cb.equal(root.get("filialId"), effectiveFilial));
            }
            if (instrumentoId != null) {
                predicates.add(cb.equal(root.get("instrumentoId"), instrumentoId));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<AgendamentoCalibracao> pageResult = repository.findAll(
            spec,
            PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "createdAt"))
        );
        List<AgendamentoCalibracao> items = pageResult.getContent();
        if (items.isEmpty()) {
            return PageResponse.from(pageResult.map(a -> AgendamentoResponse.from(a, null, null, null)));
        }

        var instIds = items.stream().map(AgendamentoCalibracao::getInstrumentoId).filter(java.util.Objects::nonNull).collect(java.util.stream.Collectors.toSet());
        Map<UUID, InstrumentoSnapshot> instMap = instIds.isEmpty() ? Map.of()
            : instrumentoRepository.findAllById(instIds).stream()
                .collect(java.util.stream.Collectors.toMap(InstrumentoSnapshot::getId, i -> i));

        var vendorIds = items.stream().map(AgendamentoCalibracao::getTerceirizadaId).filter(java.util.Objects::nonNull).collect(java.util.stream.Collectors.toSet());
        Map<UUID, String> vendorNames = vendorIds.isEmpty() ? Map.of()
            : terceirizadaRepository.findAllById(vendorIds).stream()
                .collect(java.util.stream.Collectors.toMap(TerceirizadaSnapshot::getId, TerceirizadaSnapshot::getNome));

        return PageResponse.from(pageResult.map(a -> {
            InstrumentoSnapshot inst = instMap.get(a.getInstrumentoId());
            return AgendamentoResponse.from(
                a,
                inst != null ? inst.getTag() : null,
                inst != null ? inst.getNome() : null,
                a.getTerceirizadaId() != null ? vendorNames.get(a.getTerceirizadaId()) : null
            );
        }));
    }

    @Transactional(readOnly = true)
    public AgendamentoResponse getById(UUID id, AuthenticatedActor actor) {
        AgendamentoCalibracao ag = findOrThrow(id);
        if (!actor.canAccessFilial(ag.getFilialId())) {
            throw new AccessScopeDeniedException("Consulta de agendamento fora da filial autorizada.");
        }
        return toResponse(ag);
    }

    @Transactional
    public AgendamentoResponse aprovar(UUID id, AprovarAgendamentoRequest request, AuthenticatedActor actor) {
        AgendamentoCalibracao ag = findOrThrow(id);
        if (!actor.canAccessFilial(ag.getFilialId())) {
            throw new AccessScopeDeniedException("Aprovação fora da filial autorizada.");
        }
        if (ag.getStatus() != StatusAgendamento.PENDENTE_APROVACAO) {
            throw new BusinessRuleViolationException("Somente agendamentos em PENDENTE_APROVACAO podem ser aprovados.");
        }

        UUID vendorId = (request != null && request.terceirizadaId() != null)
            ? request.terceirizadaId()
            : ag.getTerceirizadaId();
        if (vendorId == null) {
            throw new BusinessRuleViolationException("terceirizadaId", "Informe uma empresa terceirizada antes de aprovar.");
        }

        ag.setTerceirizadaId(vendorId);
        if (request != null && request.dataPrevista() != null) {
            ag.setDataPrevista(request.dataPrevista());
        }
        if (request != null && request.observacao() != null) {
            ag.setObservacao(request.observacao());
        }
        ag.setAprovadoPorInstrumentadorId(actor.parsedUserIdOrNull());
        ag.setAprovadoEm(Instant.now());
        ag.setStatus(StatusAgendamento.SOLICITACAO_ENVIADA);

        AgendamentoCalibracao saved = repository.saveAndFlush(ag);
        InstrumentoSnapshot inst = instrumentoRepository.findById(saved.getInstrumentoId()).orElse(null);
        publishBookCommand(saved, inst);
        return toResponse(saved);
    }

    @Transactional
    public AgendamentoResponse cancelar(UUID id, CancelarAgendamentoRequest request, AuthenticatedActor actor) {
        AgendamentoCalibracao ag = findOrThrow(id);
        if (!actor.canAccessFilial(ag.getFilialId())) {
            throw new AccessScopeDeniedException("Cancelamento fora da filial autorizada.");
        }
        if (ag.getStatus().isTerminal()) {
            throw new BusinessRuleViolationException("Não é possível cancelar um agendamento já " + ag.getStatus() + ".");
        }

        StatusAgendamento previousStatus = ag.getStatus();
        String motivo = request.motivo().trim();
        ag.setStatus(StatusAgendamento.CANCELADO);
        ag.setMotivoCancelamento(motivo);
        AgendamentoCalibracao saved = repository.saveAndFlush(ag);

        if (previousStatus == StatusAgendamento.SOLICITACAO_ENVIADA
            || previousStatus == StatusAgendamento.AGENDADO_TERCEIRIZADA) {
            publishCancelCommand(saved, motivo);
        }
        return toResponse(saved);
    }

    private void publishCancelCommand(AgendamentoCalibracao ag, String motivo) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("agendamentoId", ag.getId());
        payload.put("filialId", ag.getFilialId());
        payload.put("instrumentoId", ag.getInstrumentoId());
        payload.put("externalCalibrationId", ag.getExternalCalibrationId());
        payload.put("motivo", motivo);

        eventPublisher.publishEvent(new SagaMessage(
            SchedulingTopic.CALIBRATION_COMMANDS,
            ag.getId().toString(),
            SagaEnvelope.of("CancelExternalCalibrationCommand", payload)
        ));
    }

    @Transactional
    public AgendamentoResponse reenviar(UUID id, AuthenticatedActor actor) {
        AgendamentoCalibracao ag = findOrThrow(id);
        if (!actor.canAccessFilial(ag.getFilialId())) {
            throw new AccessScopeDeniedException("Reenvio fora da filial autorizada.");
        }
        if (ag.getStatus() != StatusAgendamento.FALHA_INTEGRACAO) {
            throw new BusinessRuleViolationException("Somente agendamentos em FALHA_INTEGRACAO podem ser reenviados.");
        }
        if (ag.getTerceirizadaId() == null) {
            throw new BusinessRuleViolationException("terceirizadaId", "Empresa terceirizada não definida para reenvio.");
        }

        ag.setMotivoFalha(null);
        ag.setStatus(StatusAgendamento.SOLICITACAO_ENVIADA);
        AgendamentoCalibracao saved = repository.saveAndFlush(ag);
        InstrumentoSnapshot inst = instrumentoRepository.findById(saved.getInstrumentoId()).orElse(null);
        publishBookCommand(saved, inst);
        return toResponse(saved);
    }

    public void publishBookCommand(AgendamentoCalibracao ag, InstrumentoSnapshot inst) {
        TerceirizadaSnapshot vendor = ag.getTerceirizadaId() == null ? null
            : terceirizadaRepository.findById(ag.getTerceirizadaId()).orElse(null);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("agendamentoId", ag.getId());
        payload.put("filialId", ag.getFilialId());
        payload.put("instrumentoId", ag.getInstrumentoId());
        payload.put("instrumentoTag", inst != null ? inst.getTag() : null);
        payload.put("instrumentoNome", inst != null ? inst.getNome() : null);
        payload.put("localizacao", inst != null ? inst.getLocalizacao() : null);
        payload.put("periodicidadeDias", inst != null ? inst.getPeriodicidadeDias() : null);
        payload.put("terceirizadaId", ag.getTerceirizadaId());
        payload.put("terceirizadaCodigoExterno", vendor != null ? vendor.getCodigoExterno() : null);
        payload.put("dataPrevista", ag.getDataPrevista() != null ? ag.getDataPrevista().toString() : null);

        eventPublisher.publishEvent(new SagaMessage(
            SchedulingTopic.CALIBRATION_COMMANDS,
            ag.getId().toString(),
            SagaEnvelope.of("BookExternalCalibrationCommand", payload)
        ));
    }

    private AgendamentoResponse toResponse(AgendamentoCalibracao a) {
        InstrumentoSnapshot inst = instrumentoRepository.findById(a.getInstrumentoId()).orElse(null);
        String vendorNome = a.getTerceirizadaId() == null ? null
            : terceirizadaRepository.findById(a.getTerceirizadaId())
                .map(TerceirizadaSnapshot::getNome).orElse(null);
        return AgendamentoResponse.from(
            a,
            inst != null ? inst.getTag() : null,
            inst != null ? inst.getNome() : null,
            vendorNome
        );
    }

    private AgendamentoCalibracao findOrThrow(UUID id) {
        return repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Agendamento não encontrado."));
    }

    private UUID resolveFilialScope(UUID requestedFilial, AuthenticatedActor actor) {
        if (actor.isGlobalAdmin()) {
            return requestedFilial;
        }
        UUID actorFilial = UUID.fromString(actor.filialId());
        if (requestedFilial != null && !actorFilial.equals(requestedFilial)) {
            throw new AccessScopeDeniedException("Consulta não permitida fora da filial autorizada.");
        }
        return actorFilial;
    }
}
