package com.fabrica.equipment.service;

import com.fabrica.equipment.domain.Filial;
import com.fabrica.equipment.dto.CreateFilialRequest;
import com.fabrica.equipment.dto.FilialResponse;
import com.fabrica.equipment.dto.PageResponse;
import com.fabrica.equipment.dto.UpdateFilialRequest;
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
public class FilialService {

    private final FilialRepository repository;
    private final DepartamentoRepository departamentoRepository;
    private final InstrumentoRepository instrumentoRepository;
    private final ApplicationEventPublisher eventPublisher;

    public FilialService(
        FilialRepository repository,
        DepartamentoRepository departamentoRepository,
        InstrumentoRepository instrumentoRepository,
        ApplicationEventPublisher eventPublisher
    ) {
        this.repository = repository;
        this.departamentoRepository = departamentoRepository;
        this.instrumentoRepository = instrumentoRepository;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public FilialResponse create(CreateFilialRequest request, AuthenticatedActor actor) {
        requireGlobalAdmin(actor);
        String cnpj = normalizeAndValidateCnpj(request.cnpj());
        if (repository.existsByCnpj(cnpj)) {
            throw new DuplicateResourceException("cnpj", "Já existe uma filial cadastrada com o CNPJ informado.");
        }

        Filial entity = new Filial();
        entity.setNome(request.nome().trim());
        entity.setCnpj(cnpj);
        entity.setEndereco(request.endereco());
        entity.setAtivo(true);

        Filial saved = repository.saveAndFlush(entity);
        publish(EquipmentEventType.TenantCreated, saved);
        return FilialResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public PageResponse<FilialResponse> list(Boolean ativo, String q, int page, int size, AuthenticatedActor actor) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        Specification<Filial> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (!actor.isGlobalAdmin()) {
                try {
                    predicates.add(cb.equal(root.get("id"), UUID.fromString(actor.filialId())));
                } catch (IllegalArgumentException ex) {
                    predicates.add(cb.disjunction());
                }
            }
            if (ativo != null) {
                predicates.add(cb.equal(root.get("ativo"), ativo));
            }
            if (q != null && !q.isBlank()) {
                String pattern = "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                    cb.like(cb.lower(root.get("nome")), pattern),
                    cb.like(root.get("cnpj"), "%" + q.replaceAll("\\D", "") + "%")
                ));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        Page<FilialResponse> result = repository.findAll(spec, PageRequest.of(safePage, safeSize, Sort.by("nome")))
            .map(FilialResponse::from);
        return PageResponse.from(result);
    }

    @Transactional(readOnly = true)
    public FilialResponse getById(UUID id, AuthenticatedActor actor) {
        Filial entity = findOrThrow(id);
        if (!actor.canAccessFilial(id)) {
            throw new AccessScopeDeniedException("Consulta de filial fora do escopo autorizado.");
        }
        return FilialResponse.from(entity);
    }

    @Transactional
    public FilialResponse update(UUID id, UpdateFilialRequest request, AuthenticatedActor actor) {
        requireGlobalAdmin(actor);
        Filial entity = findOrThrow(id);
        boolean wasActive = entity.isAtivo();

        if (request.cnpj() != null) {
            String cnpj = normalizeAndValidateCnpj(request.cnpj());
            if (repository.existsByCnpjAndIdNot(cnpj, id)) {
                throw new DuplicateResourceException("cnpj", "Já existe outra filial com o CNPJ informado.");
            }
            entity.setCnpj(cnpj);
        }
        if (request.nome() != null) {
            entity.setNome(request.nome().trim());
        }
        if (request.endereco() != null) {
            entity.setEndereco(request.endereco());
        }
        if (request.ativo() != null) {
            if (wasActive && !request.ativo()) {
                ensureNoActiveChildren(id);
            }
            entity.setAtivo(request.ativo());
        }

        Filial saved = repository.saveAndFlush(entity);
        EquipmentEventType eventType = (wasActive && !saved.isAtivo())
            ? EquipmentEventType.TenantDeactivated
            : EquipmentEventType.TenantUpdated;
        publish(eventType, saved);
        return FilialResponse.from(saved);
    }

    @Transactional
    public void deactivate(UUID id, AuthenticatedActor actor) {
        requireGlobalAdmin(actor);
        Filial entity = findOrThrow(id);
        ensureNoActiveChildren(id);
        if (!entity.isAtivo()) {
            return;
        }
        entity.setAtivo(false);
        Filial saved = repository.saveAndFlush(entity);
        publish(EquipmentEventType.TenantDeactivated, saved);
    }

    private void ensureNoActiveChildren(UUID filialId) {
        long activeDeptos = departamentoRepository.countByFilialIdAndAtivoTrue(filialId);
        long activeInsts = instrumentoRepository.countByFilialIdAndAtivoTrue(filialId);
        if (activeDeptos > 0 || activeInsts > 0) {
            throw new BusinessRuleViolationException(
                "Não é possível inativar a filial: existem " + activeDeptos
                    + " departamento(s) e " + activeInsts + " instrumento(s) ativo(s) vinculados."
            );
        }
    }

    private Filial findOrThrow(UUID id) {
        return repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Filial não encontrada."));
    }

    private void requireGlobalAdmin(AuthenticatedActor actor) {
        if (!actor.isGlobalAdmin()) {
            throw new AccessScopeDeniedException("Apenas administradores globais podem gerenciar filiais.");
        }
    }

    private String normalizeAndValidateCnpj(String raw) {
        String digits = raw == null ? "" : raw.replaceAll("\\D", "");
        if (digits.length() != 14) {
            throw new BusinessRuleViolationException("cnpj", "CNPJ deve conter exatamente 14 dígitos numéricos.");
        }
        return digits;
    }

    private void publish(EquipmentEventType type, Filial saved) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", saved.getId());
        payload.put("nome", saved.getNome());
        payload.put("cnpj", saved.getCnpj());
        payload.put("ativo", saved.isAtivo());
        payload.put("updatedAt", saved.getUpdatedAt());
        eventPublisher.publishEvent(new EquipmentEventMessage(
            EquipmentTopic.TENANTS,
            saved.getId().toString(),
            EquipmentDomainEvent.of(type, payload)
        ));
    }
}
