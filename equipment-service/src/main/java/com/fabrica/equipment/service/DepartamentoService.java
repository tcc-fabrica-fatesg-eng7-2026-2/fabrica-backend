package com.fabrica.equipment.service;

import com.fabrica.equipment.domain.Departamento;
import com.fabrica.equipment.domain.Filial;
import com.fabrica.equipment.dto.CreateDepartamentoRequest;
import com.fabrica.equipment.dto.DepartamentoResponse;
import com.fabrica.equipment.dto.PageResponse;
import com.fabrica.equipment.dto.UpdateDepartamentoRequest;
import com.fabrica.equipment.exception.AccessScopeDeniedException;
import com.fabrica.equipment.exception.BusinessRuleViolationException;
import com.fabrica.equipment.exception.DuplicateResourceException;
import com.fabrica.equipment.exception.ResourceNotFoundException;
import com.fabrica.equipment.messaging.EquipmentDomainEvent;
import com.fabrica.equipment.messaging.EquipmentEventMessage;
import com.fabrica.equipment.messaging.EquipmentEventType;
import com.fabrica.equipment.messaging.EquipmentTopic;
import com.fabrica.equipment.repository.DepartamentoRepository;
import com.fabrica.equipment.repository.FilialRepository;
import com.fabrica.equipment.repository.InstrumentoRepository;
import com.fabrica.equipment.security.AuthenticatedActor;
import jakarta.persistence.criteria.Predicate;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class DepartamentoService {

    private final DepartamentoRepository repository;
    private final FilialRepository filialRepository;
    private final InstrumentoRepository instrumentoRepository;
    private final ApplicationEventPublisher eventPublisher;

    public DepartamentoService(
        DepartamentoRepository repository,
        FilialRepository filialRepository,
        InstrumentoRepository instrumentoRepository,
        ApplicationEventPublisher eventPublisher
    ) {
        this.repository = repository;
        this.filialRepository = filialRepository;
        this.instrumentoRepository = instrumentoRepository;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public DepartamentoResponse create(CreateDepartamentoRequest request, AuthenticatedActor actor) {
        requireAdmin(actor);
        if (!actor.canAccessFilial(request.filialId())) {
            throw new AccessScopeDeniedException("Não é permitido criar departamento em outra filial.");
        }

        Filial filial = filialRepository.findById(request.filialId())
            .orElseThrow(() -> new BusinessRuleViolationException("filialId", "Filial informada não existe."));
        if (!filial.isAtivo()) {
            throw new BusinessRuleViolationException("filialId", "Não é permitido criar departamento em filial inativa.");
        }

        String normalizedName = request.nome().trim().toUpperCase(Locale.ROOT);
        if (repository.existsByFilialIdAndNomeIgnoreCase(request.filialId(), normalizedName)) {
            throw new DuplicateResourceException("nome", "Já existe um departamento com este nome nesta filial.");
        }

        Departamento entity = new Departamento();
        entity.setFilialId(request.filialId());
        entity.setNome(normalizedName);
        entity.setCodigo(request.codigo());
        entity.setDescricao(request.descricao());
        entity.setAtivo(true);

        Departamento saved = repository.saveAndFlush(entity);
        publish(EquipmentEventType.DepartmentCreated, saved);
        return DepartamentoResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public PageResponse<DepartamentoResponse> list(
        UUID filialId,
        Boolean ativo,
        String q,
        int page,
        int size,
        AuthenticatedActor actor
    ) {
        UUID effectiveFilial = resolveFilialScope(filialId, actor);
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);

        Specification<Departamento> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (effectiveFilial != null) {
                predicates.add(cb.equal(root.get("filialId"), effectiveFilial));
            }
            if (ativo != null) {
                predicates.add(cb.equal(root.get("ativo"), ativo));
            }
            if (q != null && !q.isBlank()) {
                String pattern = "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                    cb.like(cb.lower(root.get("nome")), pattern),
                    cb.like(cb.lower(root.get("codigo")), pattern)
                ));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<DepartamentoResponse> result = repository.findAll(spec, PageRequest.of(safePage, safeSize, Sort.by("nome")))
            .map(DepartamentoResponse::from);
        return PageResponse.from(result);
    }

    @Transactional(readOnly = true)
    public DepartamentoResponse getById(UUID id, AuthenticatedActor actor) {
        Departamento entity = findOrThrow(id);
        if (!actor.canAccessFilial(entity.getFilialId())) {
            throw new AccessScopeDeniedException("Consulta de departamento fora da filial autorizada.");
        }
        return DepartamentoResponse.from(entity);
    }

    @Transactional
    public DepartamentoResponse update(UUID id, UpdateDepartamentoRequest request, AuthenticatedActor actor) {
        requireAdmin(actor);
        Departamento entity = findOrThrow(id);
        if (!actor.canAccessFilial(entity.getFilialId())) {
            throw new AccessScopeDeniedException("Alteração não permitida fora da filial autorizada.");
        }

        boolean wasActive = entity.isAtivo();
        if (request.nome() != null) {
            String normalizedName = request.nome().trim().toUpperCase(Locale.ROOT);
            if (repository.existsByFilialIdAndNomeIgnoreCaseAndIdNot(entity.getFilialId(), normalizedName, id)) {
                throw new DuplicateResourceException("nome", "Já existe outro departamento com este nome nesta filial.");
            }
            entity.setNome(normalizedName);
        }
        if (request.codigo() != null) {
            entity.setCodigo(request.codigo());
        }
        if (request.descricao() != null) {
            entity.setDescricao(request.descricao());
        }
        if (request.ativo() != null) {
            if (wasActive && !request.ativo()) {
                ensureNoActiveInstruments(id);
            }
            entity.setAtivo(request.ativo());
        }

        Departamento saved = repository.saveAndFlush(entity);
        EquipmentEventType eventType = (wasActive && !saved.isAtivo())
            ? EquipmentEventType.DepartmentDeactivated
            : EquipmentEventType.DepartmentUpdated;
        publish(eventType, saved);
        return DepartamentoResponse.from(saved);
    }

    @Transactional
    public void deactivate(UUID id, AuthenticatedActor actor) {
        requireAdmin(actor);
        Departamento entity = findOrThrow(id);
        if (!actor.canAccessFilial(entity.getFilialId())) {
            throw new AccessScopeDeniedException("Inativação não permitida fora da filial autorizada.");
        }
        ensureNoActiveInstruments(id);
        if (!entity.isAtivo()) {
            return;
        }
        entity.setAtivo(false);
        Departamento saved = repository.saveAndFlush(entity);
        publish(EquipmentEventType.DepartmentDeactivated, saved);
    }

    private void ensureNoActiveInstruments(UUID departamentoId) {
        long activeInstruments = instrumentoRepository.countByDepartamentoIdAndAtivoTrue(departamentoId);
        if (activeInstruments > 0) {
            throw new BusinessRuleViolationException(
                "Não é possível inativar o departamento: existem " + activeInstruments + " instrumento(s) ativo(s) vinculados."
            );
        }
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

    private Departamento findOrThrow(UUID id) {
        return repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Departamento não encontrado."));
    }

    private void requireAdmin(AuthenticatedActor actor) {
        if (!actor.isAdmin()) {
            throw new AccessScopeDeniedException("Apenas administradores podem gerenciar departamentos.");
        }
    }

    private void publish(EquipmentEventType type, Departamento saved) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", saved.getId());
        payload.put("filialId", saved.getFilialId());
        payload.put("nome", saved.getNome());
        payload.put("ativo", saved.isAtivo());
        payload.put("updatedAt", saved.getUpdatedAt());
        eventPublisher.publishEvent(new EquipmentEventMessage(
            EquipmentTopic.DEPARTMENTS,
            saved.getId().toString(),
            EquipmentDomainEvent.of(type, payload)
        ));
    }
}
