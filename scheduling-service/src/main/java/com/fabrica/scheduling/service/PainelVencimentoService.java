package com.fabrica.scheduling.service;

import com.fabrica.scheduling.domain.InstrumentoSnapshot;
import com.fabrica.scheduling.domain.SituacaoPrazo;
import com.fabrica.scheduling.domain.StatusAgendamento;
import com.fabrica.scheduling.domain.TerceirizadaSnapshot;
import com.fabrica.scheduling.dto.PageResponse;
import com.fabrica.scheduling.dto.PainelVencimentoItemResponse;
import com.fabrica.scheduling.dto.UpdateCronogramaRequest;
import com.fabrica.scheduling.exception.AccessScopeDeniedException;
import com.fabrica.scheduling.exception.ResourceNotFoundException;
import com.fabrica.scheduling.repository.AgendamentoCalibracaoRepository;
import com.fabrica.scheduling.repository.InstrumentoSnapshotRepository;
import com.fabrica.scheduling.repository.TerceirizadaSnapshotRepository;
import com.fabrica.scheduling.security.AuthenticatedActor;
import jakarta.persistence.criteria.Predicate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class PainelVencimentoService {

    private static final List<StatusAgendamento> TERMINAL_STATUSES = List.of(
        StatusAgendamento.CONCLUIDO, StatusAgendamento.CANCELADO
    );

    private final InstrumentoSnapshotRepository instrumentoRepository;
    private final TerceirizadaSnapshotRepository terceirizadaRepository;
    private final AgendamentoCalibracaoRepository agendamentoRepository;
    private final int diasAntecedencia;

    public PainelVencimentoService(
        InstrumentoSnapshotRepository instrumentoRepository,
        TerceirizadaSnapshotRepository terceirizadaRepository,
        AgendamentoCalibracaoRepository agendamentoRepository,
        @Value("${scheduling.monitor.dias-antecedencia:30}") int diasAntecedencia
    ) {
        this.instrumentoRepository = instrumentoRepository;
        this.terceirizadaRepository = terceirizadaRepository;
        this.agendamentoRepository = agendamentoRepository;
        this.diasAntecedencia = diasAntecedencia;
    }

    @Transactional(readOnly = true)
    public PageResponse<PainelVencimentoItemResponse> list(
        UUID filialId,
        UUID departamentoId,
        SituacaoPrazo situacaoPrazo,
        Boolean equipamentoCritico,
        String q,
        int page,
        int size,
        AuthenticatedActor actor
    ) {
        UUID effectiveFilial = resolveFilialScope(filialId, actor);
        Specification<InstrumentoSnapshot> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.isTrue(root.get("ativo")));
            if (effectiveFilial != null) {
                predicates.add(cb.equal(root.get("filialId"), effectiveFilial));
            }
            if (departamentoId != null) {
                predicates.add(cb.equal(root.get("departamentoId"), departamentoId));
            }
            if (equipamentoCritico != null) {
                predicates.add(cb.equal(root.get("equipamentoCritico"), equipamentoCritico));
            }
            if (q != null && !q.isBlank()) {
                String pattern = "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                    cb.like(cb.lower(root.get("tag")), pattern),
                    cb.like(cb.lower(root.get("nome")), pattern)
                ));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        List<PainelVencimentoItemResponse> all = instrumentoRepository.findAll(spec, Sort.by("tag")).stream()
            .map(this::toItemResponse)
            .filter(item -> situacaoPrazo == null || item.situacaoPrazo() == situacaoPrazo)
            .toList();

        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        int from = Math.min(safePage * safeSize, all.size());
        int to = Math.min(from + safeSize, all.size());
        int totalPages = all.isEmpty() ? 0 : (int) Math.ceil((double) all.size() / safeSize);

        return new PageResponse<>(
            all.subList(from, to),
            new PageResponse.PageMeta(safePage, safeSize, all.size(), totalPages)
        );
    }

    @Transactional
    public PainelVencimentoItemResponse updateCronograma(
        UUID instrumentoId,
        UpdateCronogramaRequest request,
        AuthenticatedActor actor
    ) {
        InstrumentoSnapshot snap = instrumentoRepository.findById(instrumentoId)
            .orElseThrow(() -> new ResourceNotFoundException("Instrumento não encontrado nos snapshots de agendamento."));
        if (!actor.canAccessFilial(snap.getFilialId())) {
            throw new AccessScopeDeniedException("Alteração de cronograma fora da filial autorizada.");
        }

        if (request.dataUltimaCalibracao() != null) {
            snap.setDataUltimaCalibracao(request.dataUltimaCalibracao());
        }
        if (request.dataProximaCalibracao() != null) {
            snap.setDataProximaCalibracao(request.dataProximaCalibracao());
        } else if (request.dataUltimaCalibracao() != null) {
            int dias = snap.getPeriodicidadeDias() != null ? snap.getPeriodicidadeDias() : 365;
            snap.setDataProximaCalibracao(request.dataUltimaCalibracao().plusDays(dias));
        }
        if (request.ultimoNumeroCertificado() != null) {
            snap.setUltimoNumeroCertificado(request.ultimoNumeroCertificado().trim());
        }
        snap.setUpdatedAt(Instant.now());

        InstrumentoSnapshot saved = instrumentoRepository.saveAndFlush(snap);
        return toItemResponse(saved);
    }

    public PainelVencimentoItemResponse toItemResponse(InstrumentoSnapshot s) {
        LocalDate today = LocalDate.now();
        Long dias = s.getDataProximaCalibracao() != null
            ? ChronoUnit.DAYS.between(today, s.getDataProximaCalibracao())
            : null;
        SituacaoPrazo situacao = calcularSituacao(dias);

        String vendorNome = s.getTerceirizadaPadraoId() == null ? null
            : terceirizadaRepository.findById(s.getTerceirizadaPadraoId())
                .map(TerceirizadaSnapshot::getNome).orElse(null);

        boolean open = agendamentoRepository.existsByInstrumentoIdAndStatusNotIn(s.getId(), TERMINAL_STATUSES);

        return new PainelVencimentoItemResponse(
            s.getId(), s.getFilialId(), s.getDepartamentoId(), s.getDepartamentoNome(),
            s.getTerceirizadaPadraoId(), vendorNome, s.getTag(), s.getNome(),
            s.getClassificacao(), s.isEquipamentoCritico(), s.getPeriodicidadeDias(),
            s.isAgendamentoAutomatico(), s.getDataUltimaCalibracao(), s.getDataProximaCalibracao(),
            s.getUltimoNumeroCertificado(), dias, situacao, open
        );
    }

    private SituacaoPrazo calcularSituacao(Long dias) {
        if (dias == null) {
            return SituacaoPrazo.SEM_CRONOGRAMA;
        }
        if (dias < 0) {
            return SituacaoPrazo.ATRASADO;
        }
        if (dias <= diasAntecedencia) {
            return SituacaoPrazo.CALIBRAR;
        }
        return SituacaoPrazo.NO_PRAZO;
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
