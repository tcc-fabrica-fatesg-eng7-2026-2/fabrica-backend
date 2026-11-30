package com.fabrica.notification.service;

import com.fabrica.notification.domain.CanalNotificacao;
import com.fabrica.notification.dto.CanalNotificacaoRequest;
import com.fabrica.notification.dto.CanalNotificacaoResponse;
import com.fabrica.notification.exception.AccessScopeDeniedException;
import com.fabrica.notification.exception.ResourceNotFoundException;
import com.fabrica.notification.repository.CanalNotificacaoRepository;
import com.fabrica.platform.dto.PageResponse;
import com.fabrica.platform.security.AuthenticatedActor;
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
public class CanalNotificacaoService {

    private final CanalNotificacaoRepository repository;

    public CanalNotificacaoService(CanalNotificacaoRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public PageResponse<CanalNotificacaoResponse> list(UUID filialId, Boolean ativo, int page, int size, AuthenticatedActor actor) {
        UUID effectiveFilial = resolveFilialScope(filialId, actor);
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);

        Specification<CanalNotificacao> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (effectiveFilial != null) {
                predicates.add(cb.equal(root.get("filialId"), effectiveFilial));
            }
            if (ativo != null) {
                predicates.add(cb.equal(root.get("ativo"), ativo));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<CanalNotificacao> result = repository.findAll(spec, PageRequest.of(safePage, safeSize, Sort.by("nome")));
        return PageResponse.from(result.map(CanalNotificacaoResponse::from));
    }

    @Transactional
    public CanalNotificacaoResponse create(CanalNotificacaoRequest request, AuthenticatedActor actor) {
        if (!actor.canAccessFilial(request.filialId())) {
            throw new AccessScopeDeniedException("Cadastro de canal fora da filial autorizada.");
        }
        CanalNotificacao entity = new CanalNotificacao();
        entity.setFilialId(request.filialId());
        entity.setTipo(request.tipo());
        entity.setNome(request.nome().trim());
        entity.setDestino(request.destino().trim());
        entity.setSegredoHeader(request.segredoHeader());
        entity.setEventosHabilitados(request.eventosHabilitados() != null && !request.eventosHabilitados().isBlank()
            ? request.eventosHabilitados().trim() : "ALL");
        entity.setAtivo(true);
        return CanalNotificacaoResponse.from(repository.saveAndFlush(entity));
    }

    @Transactional
    public CanalNotificacaoResponse update(UUID id, CanalNotificacaoRequest request, AuthenticatedActor actor) {
        CanalNotificacao entity = findOrThrow(id);
        if (!actor.canAccessFilial(entity.getFilialId())) {
            throw new AccessScopeDeniedException("Alteração de canal fora da filial autorizada.");
        }
        entity.setTipo(request.tipo());
        entity.setNome(request.nome().trim());
        entity.setDestino(request.destino().trim());
        if (request.segredoHeader() != null) {
            entity.setSegredoHeader(request.segredoHeader());
        }
        if (request.eventosHabilitados() != null && !request.eventosHabilitados().isBlank()) {
            entity.setEventosHabilitados(request.eventosHabilitados().trim());
        }
        return CanalNotificacaoResponse.from(repository.saveAndFlush(entity));
    }

    @Transactional
    public void deactivate(UUID id, AuthenticatedActor actor) {
        CanalNotificacao entity = findOrThrow(id);
        if (!actor.canAccessFilial(entity.getFilialId())) {
            throw new AccessScopeDeniedException("Inativação de canal fora da filial autorizada.");
        }
        entity.setAtivo(false);
        repository.saveAndFlush(entity);
    }

    private CanalNotificacao findOrThrow(UUID id) {
        return repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Canal de notificação não encontrado."));
    }

    private UUID resolveFilialScope(UUID requestedFilial, AuthenticatedActor actor) {
        if (actor.isGlobalAdmin()) {
            return requestedFilial;
        }
        UUID actorFilial = UUID.fromString(actor.filialId());
        if (requestedFilial != null && !actorFilial.equals(requestedFilial)) {
            throw new AccessScopeDeniedException("Consulta de canais fora da filial autorizada.");
        }
        return actorFilial;
    }
}
