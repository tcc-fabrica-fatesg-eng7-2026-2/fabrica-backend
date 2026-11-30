package com.fabrica.equipment.service;

import com.fabrica.equipment.domain.EmpresaTerceirizada;
import com.fabrica.equipment.dto.CreateTerceirizadaRequest;
import com.fabrica.equipment.dto.PageResponse;
import com.fabrica.equipment.dto.TerceirizadaResponse;
import com.fabrica.equipment.dto.UpdateTerceirizadaRequest;
import com.fabrica.equipment.exception.AccessScopeDeniedException;
import com.fabrica.equipment.exception.BusinessRuleViolationException;
import com.fabrica.equipment.exception.DuplicateResourceException;
import com.fabrica.equipment.exception.ResourceNotFoundException;
import com.fabrica.equipment.messaging.EquipmentDomainEvent;
import com.fabrica.equipment.messaging.EquipmentEventMessage;
import com.fabrica.equipment.messaging.EquipmentEventType;
import com.fabrica.equipment.messaging.EquipmentTopic;
import com.fabrica.equipment.repository.EmpresaTerceirizadaRepository;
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
public class TerceirizadaService {

    private final EmpresaTerceirizadaRepository repository;
    private final InstrumentoRepository instrumentoRepository;
    private final ApplicationEventPublisher eventPublisher;

    public TerceirizadaService(
        EmpresaTerceirizadaRepository repository,
        InstrumentoRepository instrumentoRepository,
        ApplicationEventPublisher eventPublisher
    ) {
        this.repository = repository;
        this.instrumentoRepository = instrumentoRepository;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public TerceirizadaResponse create(CreateTerceirizadaRequest request, AuthenticatedActor actor) {
        requireAdmin(actor);
        String cnpj = normalizeAndValidateCnpj(request.cnpj());
        if (repository.existsByCnpj(cnpj)) {
            throw new DuplicateResourceException("cnpj", "Já existe uma empresa terceirizada com o CNPJ informado.");
        }

        EmpresaTerceirizada entity = new EmpresaTerceirizada();
        entity.setNome(request.nome().trim());
        entity.setCnpj(cnpj);
        entity.setEmailContato(request.emailContato());
        entity.setTelefoneContato(request.telefoneContato());
        entity.setCodigoExterno(request.codigoExterno());
        entity.setAtivo(true);

        EmpresaTerceirizada saved = repository.saveAndFlush(entity);
        publish(EquipmentEventType.VendorCreated, saved);
        return TerceirizadaResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public PageResponse<TerceirizadaResponse> list(Boolean ativo, String q, int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        Specification<EmpresaTerceirizada> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (ativo != null) {
                predicates.add(cb.equal(root.get("ativo"), ativo));
            }
            if (q != null && !q.isBlank()) {
                String pattern = "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
                String digits = q.replaceAll("\\D", "");
                if (!digits.isEmpty()) {
                    predicates.add(cb.or(
                        cb.like(cb.lower(root.get("nome")), pattern),
                        cb.like(root.get("cnpj"), "%" + digits + "%")
                    ));
                } else {
                    predicates.add(cb.like(cb.lower(root.get("nome")), pattern));
                }
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        Page<TerceirizadaResponse> result = repository.findAll(spec, PageRequest.of(safePage, safeSize, Sort.by("nome")))
            .map(TerceirizadaResponse::from);
        return PageResponse.from(result);
    }

    @Transactional(readOnly = true)
    public TerceirizadaResponse getById(UUID id) {
        return TerceirizadaResponse.from(findOrThrow(id));
    }

    @Transactional
    public TerceirizadaResponse update(UUID id, UpdateTerceirizadaRequest request, AuthenticatedActor actor) {
        requireAdmin(actor);
        EmpresaTerceirizada entity = findOrThrow(id);
        boolean wasActive = entity.isAtivo();

        if (request.cnpj() != null) {
            String cnpj = normalizeAndValidateCnpj(request.cnpj());
            if (repository.existsByCnpjAndIdNot(cnpj, id)) {
                throw new DuplicateResourceException("cnpj", "Já existe outra empresa terceirizada com o CNPJ informado.");
            }
            entity.setCnpj(cnpj);
        }
        if (request.nome() != null) {
            entity.setNome(request.nome().trim());
        }
        if (request.emailContato() != null) {
            entity.setEmailContato(request.emailContato());
        }
        if (request.telefoneContato() != null) {
            entity.setTelefoneContato(request.telefoneContato());
        }
        if (request.codigoExterno() != null) {
            entity.setCodigoExterno(request.codigoExterno());
        }
        if (request.ativo() != null) {
            if (wasActive && !request.ativo()) {
                ensureNoActiveInstruments(id);
            }
            entity.setAtivo(request.ativo());
        }

        EmpresaTerceirizada saved = repository.saveAndFlush(entity);
        EquipmentEventType eventType = (wasActive && !saved.isAtivo())
            ? EquipmentEventType.VendorDeactivated
            : EquipmentEventType.VendorUpdated;
        publish(eventType, saved);
        return TerceirizadaResponse.from(saved);
    }

    @Transactional
    public void deactivate(UUID id, AuthenticatedActor actor) {
        requireAdmin(actor);
        EmpresaTerceirizada entity = findOrThrow(id);
        ensureNoActiveInstruments(id);
        if (!entity.isAtivo()) {
            return;
        }
        entity.setAtivo(false);
        EmpresaTerceirizada saved = repository.saveAndFlush(entity);
        publish(EquipmentEventType.VendorDeactivated, saved);
    }

    private void ensureNoActiveInstruments(UUID vendorId) {
        long count = instrumentoRepository.countByTerceirizadaPadraoIdAndAtivoTrue(vendorId);
        if (count > 0) {
            throw new BusinessRuleViolationException(
                "Não é possível inativar a empresa terceirizada: existem " + count + " instrumento(s) ativo(s) vinculados."
            );
        }
    }

    private EmpresaTerceirizada findOrThrow(UUID id) {
        return repository.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("Empresa terceirizada não encontrada."));
    }

    private void requireAdmin(AuthenticatedActor actor) {
        if (!actor.isAdmin()) {
            throw new AccessScopeDeniedException("Apenas administradores podem gerenciar empresas terceirizadas.");
        }
    }

    private String normalizeAndValidateCnpj(String raw) {
        String digits = raw == null ? "" : raw.replaceAll("\\D", "");
        if (digits.length() != 14) {
            throw new BusinessRuleViolationException("cnpj", "CNPJ deve conter exatamente 14 dígitos numéricos.");
        }
        return digits;
    }

    private void publish(EquipmentEventType type, EmpresaTerceirizada saved) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", saved.getId());
        payload.put("nome", saved.getNome());
        payload.put("cnpj", saved.getCnpj());
        payload.put("codigoExterno", saved.getCodigoExterno());
        payload.put("ativo", saved.isAtivo());
        payload.put("updatedAt", saved.getUpdatedAt());
        eventPublisher.publishEvent(new EquipmentEventMessage(
            EquipmentTopic.VENDORS,
            saved.getId().toString(),
            EquipmentDomainEvent.of(type, payload)
        ));
    }
}
