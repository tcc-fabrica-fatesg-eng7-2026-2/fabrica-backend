package com.fabrica.scheduling.service;

import com.fabrica.scheduling.domain.AgendamentoCalibracao;
import com.fabrica.scheduling.domain.CertificadoCalibracao;
import com.fabrica.scheduling.domain.InstrumentadorSnapshot;
import com.fabrica.scheduling.domain.InstrumentoSnapshot;
import com.fabrica.scheduling.domain.StatusAgendamento;
import com.fabrica.scheduling.domain.StatusValidacaoCertificado;
import com.fabrica.scheduling.domain.TipoOrigemAgendamento;
import com.fabrica.scheduling.dto.CertificadoResponse;
import com.fabrica.scheduling.dto.PageResponse;
import com.fabrica.scheduling.dto.ValidarCertificadoRequest;
import com.fabrica.scheduling.exception.AccessScopeDeniedException;
import com.fabrica.scheduling.exception.BusinessRuleViolationException;
import com.fabrica.scheduling.exception.ResourceNotFoundException;
import com.fabrica.scheduling.messaging.SagaEnvelope;
import com.fabrica.scheduling.messaging.SagaMessage;
import com.fabrica.scheduling.messaging.SchedulingTopic;
import com.fabrica.scheduling.repository.AgendamentoCalibracaoRepository;
import com.fabrica.scheduling.repository.CertificadoCalibracaoRepository;
import com.fabrica.scheduling.repository.InstrumentadorSnapshotRepository;
import com.fabrica.scheduling.repository.InstrumentoSnapshotRepository;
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
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class CertificadoService {

    private final CertificadoCalibracaoRepository repository;
    private final AgendamentoCalibracaoRepository agendamentoRepository;
    private final InstrumentoSnapshotRepository instrumentoRepository;
    private final InstrumentadorSnapshotRepository instrumentadorRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final MeterRegistry meterRegistry;

    public CertificadoService(
        CertificadoCalibracaoRepository repository,
        AgendamentoCalibracaoRepository agendamentoRepository,
        InstrumentoSnapshotRepository instrumentoRepository,
        InstrumentadorSnapshotRepository instrumentadorRepository,
        ApplicationEventPublisher eventPublisher,
        MeterRegistry meterRegistry
    ) {
        this.repository = repository;
        this.agendamentoRepository = agendamentoRepository;
        this.instrumentoRepository = instrumentoRepository;
        this.instrumentadorRepository = instrumentadorRepository;
        this.eventPublisher = eventPublisher;
        this.meterRegistry = meterRegistry;
    }

    @Transactional(readOnly = true)
    public PageResponse<CertificadoResponse> list(
        UUID filialId,
        UUID instrumentoId,
        StatusValidacaoCertificado statusValidacao,
        String q,
        int page,
        int size,
        AuthenticatedActor actor
    ) {
        UUID effectiveFilial = resolveFilialScope(filialId, actor);
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);

        Specification<CertificadoCalibracao> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (effectiveFilial != null) {
                predicates.add(cb.equal(root.get("filialId"), effectiveFilial));
            }
            if (instrumentoId != null) {
                predicates.add(cb.equal(root.get("instrumentoId"), instrumentoId));
            }
            if (statusValidacao != null) {
                predicates.add(cb.equal(root.get("statusValidacao"), statusValidacao));
            }
            if (q != null && !q.isBlank()) {
                String pattern = "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                    cb.like(cb.lower(root.get("numeroCertificado")), pattern),
                    cb.like(cb.lower(root.get("numeroCertificadoAnterior")), pattern)
                ));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<CertificadoCalibracao> pageResult = repository.findAll(
            spec,
            PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "createdAt"))
        );
        List<CertificadoCalibracao> items = pageResult.getContent();
        if (items.isEmpty()) {
            return PageResponse.from(pageResult.map(c -> CertificadoResponse.from(c, null)));
        }

        var instIds = items.stream().map(CertificadoCalibracao::getInstrumentoId).filter(java.util.Objects::nonNull).collect(java.util.stream.Collectors.toSet());
        Map<UUID, String> tagsByInst = instIds.isEmpty() ? Map.of()
            : instrumentoRepository.findAllById(instIds).stream()
                .collect(java.util.stream.Collectors.toMap(InstrumentoSnapshot::getId, InstrumentoSnapshot::getTag));

        return PageResponse.from(pageResult.map(c -> CertificadoResponse.from(c, tagsByInst.get(c.getInstrumentoId()))));
    }

    @Transactional(readOnly = true)
    public CertificadoResponse getById(UUID id, AuthenticatedActor actor) {
        CertificadoCalibracao cert = findOrThrow(id);
        if (!actor.canAccessFilial(cert.getFilialId())) {
            throw new AccessScopeDeniedException("Consulta de certificado fora da filial autorizada.");
        }
        return toResponse(cert);
    }

    @Transactional
    public CertificadoResponse validar(UUID id, ValidarCertificadoRequest request, AuthenticatedActor actor) {
        CertificadoCalibracao cert = findOrThrow(id);
        if (!actor.canAccessFilial(cert.getFilialId())) {
            throw new AccessScopeDeniedException("Validação de certificado fora da filial autorizada.");
        }
        if (cert.getStatusValidacao() != StatusValidacaoCertificado.AGUARDANDO_VALIDACAO) {
            throw new BusinessRuleViolationException("Certificado já validado anteriormente (registro imutável para auditoria).");
        }
        if (request.statusValidacao() != StatusValidacaoCertificado.APROVADO
            && request.statusValidacao() != StatusValidacaoCertificado.REPROVADO) {
            throw new BusinessRuleViolationException("statusValidacao", "Decisão de validação deve ser APROVADO ou REPROVADO.");
        }

        UUID actorUuid = actor.parsedUserIdOrNull();
        String validatorName = actorUuid == null ? actor.login()
            : instrumentadorRepository.findById(actorUuid)
                .map(InstrumentadorSnapshot::getNome)
                .orElse(actor.login());

        cert.setStatusValidacao(request.statusValidacao());
        cert.setErroMaximoEncontrado(request.erroMaximoEncontrado());
        cert.setPontoMaiorErro(request.pontoMaiorErro());
        cert.setErro(request.erro());
        cert.setErroMaximoAceitavel(request.erroMaximoAceitavel());
        if (request.unidadeMedida() != null) {
            cert.setUnidadeMedida(request.unidadeMedida());
        }
        cert.setRequerCorrecao(request.requerCorrecao());
        cert.setObservacao(request.observacao());
        cert.setValidadoPorInstrumentadorId(actorUuid);
        cert.setValidadoPorNome(validatorName);
        cert.setValidadoEm(Instant.now());

        CertificadoCalibracao savedCert = repository.saveAndFlush(cert);

        AgendamentoCalibracao ag = agendamentoRepository.findById(savedCert.getAgendamentoId()).orElse(null);
        if (ag != null) {
            ag.setStatus(StatusAgendamento.CONCLUIDO);
            agendamentoRepository.saveAndFlush(ag);
        }

        InstrumentoSnapshot snap = instrumentoRepository.findById(savedCert.getInstrumentoId()).orElse(null);
        UUID agendamentoCorretivoId = null;

        if (savedCert.getStatusValidacao() == StatusValidacaoCertificado.APROVADO && snap != null) {
            int periodicidade = snap.getPeriodicidadeDias() != null ? snap.getPeriodicidadeDias() : 365;
            LocalDate calDate = savedCert.getDataCalibracao();
            if (calDate != null) {
                snap.setDataUltimaCalibracao(calDate);
                snap.setDataProximaCalibracao(calDate.plusDays(periodicidade));
            }
            snap.setUltimoNumeroCertificado(savedCert.getNumeroCertificado());
            snap.setUpdatedAt(Instant.now());
            snap = instrumentoRepository.saveAndFlush(snap);
        } else if (savedCert.getStatusValidacao() == StatusValidacaoCertificado.REPROVADO
            && Boolean.TRUE.equals(request.reagendarCorretiva())) {
            boolean alreadyOpen = agendamentoRepository.existsByInstrumentoIdAndStatusNotIn(
                savedCert.getInstrumentoId(), AgendamentoService.TERMINAL_STATUSES
            );
            if (!alreadyOpen) {
                AgendamentoCalibracao corretivo = new AgendamentoCalibracao();
                corretivo.setFilialId(savedCert.getFilialId());
                corretivo.setInstrumentoId(savedCert.getInstrumentoId());
                corretivo.setTerceirizadaId(snap != null ? snap.getTerceirizadaPadraoId() : null);
                corretivo.setTipoOrigem(TipoOrigemAgendamento.MANUAL);
                corretivo.setStatus(StatusAgendamento.PENDENTE_APROVACAO);
                corretivo.setDataPrevista(LocalDate.now());
                corretivo.setObservacao("Reagendamento corretivo após reprovação do certificado " + savedCert.getNumeroCertificado() + ".");
                agendamentoCorretivoId = agendamentoRepository.saveAndFlush(corretivo).getId();
            }
        }

        publishConcludedEvent(savedCert, snap);
        meterRegistry.counter(
            "fabrica.calibration.certificates.validated",
            "decision", savedCert.getStatusValidacao().name()
        ).increment();

        return CertificadoResponse.from(savedCert, snap != null ? snap.getTag() : null, agendamentoCorretivoId);
    }

    private void publishConcludedEvent(CertificadoCalibracao cert, InstrumentoSnapshot snap) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("agendamentoId", cert.getAgendamentoId());
        payload.put("filialId", cert.getFilialId());
        payload.put("instrumentoId", cert.getInstrumentoId());
        payload.put("instrumentoTag", snap != null ? snap.getTag() : null);
        payload.put("certificadoId", cert.getId());
        payload.put("numeroCertificado", cert.getNumeroCertificado());
        payload.put("numeroCertificadoAnterior", cert.getNumeroCertificadoAnterior());
        payload.put("dataCalibracao", cert.getDataCalibracao() != null ? cert.getDataCalibracao().toString() : null);
        payload.put("proximaCalibracao", snap != null && snap.getDataProximaCalibracao() != null
            ? snap.getDataProximaCalibracao().toString() : null);
        payload.put("statusValidacao", cert.getStatusValidacao().name());
        payload.put("validadoPorNome", cert.getValidadoPorNome());

        eventPublisher.publishEvent(new SagaMessage(
            SchedulingTopic.CALIBRATION_EVENTS,
            cert.getAgendamentoId().toString(),
            SagaEnvelope.of("CalibrationConcluded", payload)
        ));
    }

    private CertificadoResponse toResponse(CertificadoCalibracao c) {
        String tag = instrumentoRepository.findById(c.getInstrumentoId())
            .map(InstrumentoSnapshot::getTag).orElse(null);
        return CertificadoResponse.from(c, tag);
    }

    private CertificadoCalibracao findOrThrow(UUID id) {
        return repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Certificado não encontrado."));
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
