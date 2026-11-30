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
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class PainelVencimentoService {

    private static final List<StatusAgendamento> TERMINAL_STATUSES = List.of(
        StatusAgendamento.CONCLUIDO, StatusAgendamento.CANCELADO
    );

    private final InstrumentoSnapshotRepository instrumentoRepository;
    private final TerceirizadaSnapshotRepository terceirizadaRepository;
    private final AgendamentoCalibracaoRepository agendamentoRepository;
    private final ParametroSnapshotResolver parametroResolver;

    public PainelVencimentoService(
        InstrumentoSnapshotRepository instrumentoRepository,
        TerceirizadaSnapshotRepository terceirizadaRepository,
        AgendamentoCalibracaoRepository agendamentoRepository,
        ParametroSnapshotResolver parametroResolver
    ) {
        this.instrumentoRepository = instrumentoRepository;
        this.terceirizadaRepository = terceirizadaRepository;
        this.agendamentoRepository = agendamentoRepository;
        this.parametroResolver = parametroResolver;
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
        LocalDate today = LocalDate.now();
        ParametroSnapshotResolver.DiasAntecedenciaWindow window = parametroResolver.loadDiasAntecedenciaWindow();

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
            if (situacaoPrazo != null) {
                switch (situacaoPrazo) {
                    case SEM_CRONOGRAMA -> predicates.add(cb.isNull(root.get("dataProximaCalibracao")));
                    case ATRASADO -> predicates.add(cb.lessThan(root.get("dataProximaCalibracao"), today));
                    case CALIBRAR -> {
                        if (effectiveFilial != null || window.filialOverrides().isEmpty()) {
                            LocalDate limitDate = today.plusDays(window.forFilial(effectiveFilial));
                            predicates.add(cb.between(root.get("dataProximaCalibracao"), today, limitDate));
                        } else {
                            List<Predicate> branches = new ArrayList<>();
                            for (Map.Entry<UUID, Integer> entry : window.filialOverrides().entrySet()) {
                                branches.add(cb.and(
                                    cb.equal(root.get("filialId"), entry.getKey()),
                                    cb.between(root.get("dataProximaCalibracao"), today, today.plusDays(entry.getValue()))
                                ));
                            }
                            branches.add(cb.and(
                                cb.not(root.get("filialId").in(window.filialOverrides().keySet())),
                                cb.between(root.get("dataProximaCalibracao"), today, today.plusDays(window.globalDays()))
                            ));
                            predicates.add(cb.or(branches.toArray(new Predicate[0])));
                        }
                    }
                    case NO_PRAZO -> {
                        if (effectiveFilial != null || window.filialOverrides().isEmpty()) {
                            LocalDate limitDate = today.plusDays(window.forFilial(effectiveFilial));
                            predicates.add(cb.greaterThan(root.get("dataProximaCalibracao"), limitDate));
                        } else {
                            List<Predicate> branches = new ArrayList<>();
                            for (Map.Entry<UUID, Integer> entry : window.filialOverrides().entrySet()) {
                                branches.add(cb.and(
                                    cb.equal(root.get("filialId"), entry.getKey()),
                                    cb.greaterThan(root.get("dataProximaCalibracao"), today.plusDays(entry.getValue()))
                                ));
                            }
                            branches.add(cb.and(
                                cb.not(root.get("filialId").in(window.filialOverrides().keySet())),
                                cb.greaterThan(root.get("dataProximaCalibracao"), today.plusDays(window.globalDays()))
                            ));
                            predicates.add(cb.or(branches.toArray(new Predicate[0])));
                        }
                    }
                }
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

        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        Page<InstrumentoSnapshot> pageResult = instrumentoRepository.findAll(
            spec,
            PageRequest.of(safePage, safeSize, Sort.by("tag"))
        );

        List<InstrumentoSnapshot> items = pageResult.getContent();
        if (items.isEmpty()) {
            return new PageResponse<>(
                Collections.emptyList(),
                new PageResponse.PageMeta(
                    pageResult.getNumber(),
                    pageResult.getSize(),
                    pageResult.getTotalElements(),
                    pageResult.getTotalPages()
                )
            );
        }

        // Batch loading (elimina N+1: apenas 2 queries fixas por página)
        Set<UUID> vendorIds = items.stream()
            .map(InstrumentoSnapshot::getTerceirizadaPadraoId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
        Map<UUID, String> vendorNames = vendorIds.isEmpty()
            ? Collections.emptyMap()
            : terceirizadaRepository.findAllById(vendorIds).stream()
                .collect(Collectors.toMap(TerceirizadaSnapshot::getId, TerceirizadaSnapshot::getNome));

        Set<UUID> instrumentoIds = items.stream().map(InstrumentoSnapshot::getId).collect(Collectors.toSet());
        Set<UUID> openBookingIds = agendamentoRepository.findInstrumentoIdsWithOpenBooking(instrumentoIds, TERMINAL_STATUSES);

        List<PainelVencimentoItemResponse> mapped = items.stream()
            .map(s -> toItemResponse(
                s,
                today,
                s.getTerceirizadaPadraoId() != null ? vendorNames.get(s.getTerceirizadaPadraoId()) : null,
                openBookingIds.contains(s.getId()),
                window.forFilial(s.getFilialId())
            ))
            .toList();

        return new PageResponse<>(
            mapped,
            new PageResponse.PageMeta(
                pageResult.getNumber(),
                pageResult.getSize(),
                pageResult.getTotalElements(),
                pageResult.getTotalPages()
            )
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
        String vendorNome = s.getTerceirizadaPadraoId() == null ? null
            : terceirizadaRepository.findById(s.getTerceirizadaPadraoId())
                .map(TerceirizadaSnapshot::getNome).orElse(null);
        boolean open = agendamentoRepository.existsByInstrumentoIdAndStatusNotIn(s.getId(), TERMINAL_STATUSES);
        return toItemResponse(s, LocalDate.now(), vendorNome, open, parametroResolver.resolveDiasAntecedencia(s.getFilialId()));
    }

    private PainelVencimentoItemResponse toItemResponse(
        InstrumentoSnapshot s,
        LocalDate today,
        String vendorNome,
        boolean open,
        int diasAntecedenciaFilial
    ) {
        Long dias = s.getDataProximaCalibracao() != null
            ? ChronoUnit.DAYS.between(today, s.getDataProximaCalibracao())
            : null;
        SituacaoPrazo situacao = calcularSituacao(dias, diasAntecedenciaFilial);

        return new PainelVencimentoItemResponse(
            s.getId(), s.getFilialId(), s.getDepartamentoId(), s.getDepartamentoNome(),
            s.getTerceirizadaPadraoId(), vendorNome, s.getTag(), s.getNome(),
            s.getClassificacao(), s.isEquipamentoCritico(), s.getPeriodicidadeDias(),
            s.isAgendamentoAutomatico(), s.getDataUltimaCalibracao(), s.getDataProximaCalibracao(),
            s.getUltimoNumeroCertificado(), dias, situacao, open
        );
    }

    private SituacaoPrazo calcularSituacao(Long dias, int diasAntecedenciaFilial) {
        if (dias == null) {
            return SituacaoPrazo.SEM_CRONOGRAMA;
        }
        if (dias < 0) {
            return SituacaoPrazo.ATRASADO;
        }
        if (dias <= diasAntecedenciaFilial) {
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
