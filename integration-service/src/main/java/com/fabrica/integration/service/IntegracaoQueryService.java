package com.fabrica.integration.service;

import com.fabrica.integration.domain.IntegracaoCalibracao;
import com.fabrica.integration.domain.LogIntegracao;
import com.fabrica.integration.domain.StatusIntegracao;
import com.fabrica.integration.domain.TipoOperacaoIntegracao;
import com.fabrica.integration.dto.IntegracaoCalibracaoResponse;
import com.fabrica.integration.dto.LogIntegracaoResponse;
import com.fabrica.integration.dto.PageResponse;
import com.fabrica.integration.exception.AccessScopeDeniedException;
import com.fabrica.integration.repository.IntegracaoCalibracaoRepository;
import com.fabrica.integration.repository.LogIntegracaoRepository;
import com.fabrica.integration.security.AuthenticatedActor;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class IntegracaoQueryService {

    private final IntegracaoCalibracaoRepository integracaoRepository;
    private final LogIntegracaoRepository logRepository;

    public IntegracaoQueryService(
        IntegracaoCalibracaoRepository integracaoRepository,
        LogIntegracaoRepository logRepository
    ) {
        this.integracaoRepository = integracaoRepository;
        this.logRepository = logRepository;
    }

    @Transactional(readOnly = true)
    public PageResponse<IntegracaoCalibracaoResponse> listarStatus(
        UUID filialId,
        UUID agendamentoId,
        StatusIntegracao status,
        int page,
        int size,
        AuthenticatedActor actor
    ) {
        UUID effectiveFilial = resolveFilialScope(filialId, actor);
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);

        Specification<IntegracaoCalibracao> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (effectiveFilial != null) {
                predicates.add(cb.equal(root.get("filialId"), effectiveFilial));
            }
            if (agendamentoId != null) {
                predicates.add(cb.equal(root.get("agendamentoId"), agendamentoId));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<IntegracaoCalibracaoResponse> result = integracaoRepository.findAll(
            spec,
            PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "updatedAt"))
        ).map(IntegracaoCalibracaoResponse::from);
        return PageResponse.from(result);
    }

    @Transactional(readOnly = true)
    public PageResponse<LogIntegracaoResponse> listarLogs(
        UUID filialId,
        UUID agendamentoId,
        TipoOperacaoIntegracao tipoOperacao,
        Boolean sucesso,
        int page,
        int size,
        AuthenticatedActor actor
    ) {
        UUID effectiveFilial = resolveFilialScope(filialId, actor);
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);

        Specification<LogIntegracao> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (effectiveFilial != null) {
                predicates.add(cb.equal(root.get("filialId"), effectiveFilial));
            }
            if (agendamentoId != null) {
                predicates.add(cb.equal(root.get("agendamentoId"), agendamentoId));
            }
            if (tipoOperacao != null) {
                predicates.add(cb.equal(root.get("tipoOperacao"), tipoOperacao));
            }
            if (sucesso != null) {
                predicates.add(cb.equal(root.get("sucesso"), sucesso));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<LogIntegracaoResponse> result = logRepository.findAll(
            spec,
            PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "ocorridoEm"))
        ).map(LogIntegracaoResponse::from);
        return PageResponse.from(result);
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
