package com.fabrica.equipment.service;

import com.fabrica.equipment.domain.ClassificacaoInstrumento;
import com.fabrica.equipment.domain.Departamento;
import com.fabrica.equipment.domain.EmpresaTerceirizada;
import com.fabrica.equipment.domain.Filial;
import com.fabrica.equipment.domain.FrequenciaCalibracao;
import com.fabrica.equipment.domain.Instrumento;
import com.fabrica.equipment.dto.CreateInstrumentoRequest;
import com.fabrica.equipment.dto.InstrumentoResponse;
import com.fabrica.equipment.dto.PageResponse;
import com.fabrica.equipment.dto.UpdateInstrumentoRequest;
import com.fabrica.equipment.exception.AccessScopeDeniedException;
import com.fabrica.equipment.exception.BusinessRuleViolationException;
import com.fabrica.equipment.exception.DuplicateResourceException;
import com.fabrica.equipment.exception.ResourceNotFoundException;
import com.fabrica.equipment.messaging.EquipmentDomainEvent;
import com.fabrica.equipment.messaging.EquipmentEventMessage;
import com.fabrica.equipment.messaging.EquipmentEventType;
import com.fabrica.equipment.messaging.EquipmentTopic;
import com.fabrica.equipment.repository.DepartamentoRepository;
import com.fabrica.equipment.repository.EmpresaTerceirizadaRepository;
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
public class InstrumentoService {

    private final InstrumentoRepository repository;
    private final FilialRepository filialRepository;
    private final DepartamentoRepository departamentoRepository;
    private final EmpresaTerceirizadaRepository terceirizadaRepository;
    private final ApplicationEventPublisher eventPublisher;

    public InstrumentoService(
        InstrumentoRepository repository,
        FilialRepository filialRepository,
        DepartamentoRepository departamentoRepository,
        EmpresaTerceirizadaRepository terceirizadaRepository,
        ApplicationEventPublisher eventPublisher
    ) {
        this.repository = repository;
        this.filialRepository = filialRepository;
        this.departamentoRepository = departamentoRepository;
        this.terceirizadaRepository = terceirizadaRepository;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public InstrumentoResponse create(CreateInstrumentoRequest request, AuthenticatedActor actor) {
        if (!actor.canAccessFilial(request.filialId())) {
            throw new AccessScopeDeniedException("Não é permitido cadastrar instrumento em outra filial.");
        }

        Filial filial = filialRepository.findById(request.filialId())
            .orElseThrow(() -> new BusinessRuleViolationException("filialId", "Filial informada não existe."));
        if (!filial.isAtivo()) {
            throw new BusinessRuleViolationException("filialId", "Filial informada está inativa.");
        }

        Departamento depto = validateDepartamentoForFilial(request.departamentoId(), request.filialId());
        EmpresaTerceirizada vendor = validateTerceirizadaIfPresent(request.terceirizadaPadraoId());

        String normalizedTag = request.tag().trim().toUpperCase(Locale.ROOT);
        if (repository.existsByFilialIdAndTagIgnoreCase(request.filialId(), normalizedTag)) {
            throw new DuplicateResourceException("tag", "Já existe um instrumento com esta TAG na filial informada.");
        }

        validateIntervals(request.rangeInicial(), request.rangeFinal(), request.faixaUsoInicial(), request.faixaUsoFinal());
        int periodicidadeDias = resolvePeriodicidadeDias(request.frequencia(), request.periodicidadeDias());

        Instrumento entity = new Instrumento();
        entity.setFilialId(request.filialId());
        entity.setDepartamentoId(request.departamentoId());
        entity.setTerceirizadaPadraoId(request.terceirizadaPadraoId());
        entity.setTag(normalizedTag);
        entity.setTagAnterior(request.tagAnterior());
        entity.setCorEtiqueta(request.corEtiqueta());
        entity.setNome(request.nome());
        entity.setLocalizacao(request.localizacao());
        entity.setEquipamentoAssociado(request.equipamentoAssociado());
        entity.setDescricao(request.descricao());
        entity.setRangeInicial(request.rangeInicial());
        entity.setRangeFinal(request.rangeFinal());
        entity.setFaixaUsoInicial(request.faixaUsoInicial());
        entity.setFaixaUsoFinal(request.faixaUsoFinal());
        entity.setUnidadeMedida(request.unidadeMedida());
        entity.setClassificacao(request.classificacao());
        entity.setEquipamentoCritico(request.equipamentoCritico());
        entity.setFrequencia(request.frequencia());
        entity.setPeriodicidadeDias(periodicidadeDias);
        entity.setNumeroSap(request.numeroSap());
        entity.setNumeroPlano(request.numeroPlano());
        entity.setAgendamentoAutomatico(request.agendamentoAutomatico());
        entity.setAtivo(true);

        Instrumento saved = repository.saveAndFlush(entity);
        publish(EquipmentEventType.InstrumentCreated, saved, depto.getNome());
        return InstrumentoResponse.from(saved, depto.getNome(), vendor != null ? vendor.getNome() : null);
    }

    @Transactional(readOnly = true)
    public PageResponse<InstrumentoResponse> list(
        UUID filialId,
        UUID departamentoId,
        UUID terceirizadaPadraoId,
        ClassificacaoInstrumento classificacao,
        Boolean equipamentoCritico,
        FrequenciaCalibracao frequencia,
        Boolean agendamentoAutomatico,
        Boolean ativo,
        String q,
        int page,
        int size,
        AuthenticatedActor actor
    ) {
        UUID effectiveFilial = resolveFilialScope(filialId, actor);
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);

        Specification<Instrumento> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (effectiveFilial != null) {
                predicates.add(cb.equal(root.get("filialId"), effectiveFilial));
            }
            if (departamentoId != null) {
                predicates.add(cb.equal(root.get("departamentoId"), departamentoId));
            }
            if (terceirizadaPadraoId != null) {
                predicates.add(cb.equal(root.get("terceirizadaPadraoId"), terceirizadaPadraoId));
            }
            if (classificacao != null) {
                predicates.add(cb.equal(root.get("classificacao"), classificacao));
            }
            if (equipamentoCritico != null) {
                predicates.add(cb.equal(root.get("equipamentoCritico"), equipamentoCritico));
            }
            if (frequencia != null) {
                predicates.add(cb.equal(root.get("frequencia"), frequencia));
            }
            if (agendamentoAutomatico != null) {
                predicates.add(cb.equal(root.get("agendamentoAutomatico"), agendamentoAutomatico));
            }
            if (ativo != null) {
                predicates.add(cb.equal(root.get("ativo"), ativo));
            }
            if (q != null && !q.isBlank()) {
                String pattern = "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                    cb.like(cb.lower(root.get("tag")), pattern),
                    cb.like(cb.lower(root.get("nome")), pattern),
                    cb.like(cb.lower(root.get("localizacao")), pattern),
                    cb.like(cb.lower(root.get("equipamentoAssociado")), pattern),
                    cb.like(cb.lower(root.get("numeroSap")), pattern)
                ));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<Instrumento> pageResult = repository.findAll(spec, PageRequest.of(safePage, safeSize, Sort.by("tag")));
        List<Instrumento> items = pageResult.getContent();
        if (items.isEmpty()) {
            return PageResponse.from(pageResult.map(i -> InstrumentoResponse.from(i, null, null)));
        }

        var deptoIds = items.stream().map(Instrumento::getDepartamentoId).filter(java.util.Objects::nonNull).collect(java.util.stream.Collectors.toSet());
        Map<UUID, String> deptoNames = deptoIds.isEmpty() ? Map.of()
            : departamentoRepository.findAllById(deptoIds).stream()
                .collect(java.util.stream.Collectors.toMap(Departamento::getId, Departamento::getNome));

        var vendorIds = items.stream().map(Instrumento::getTerceirizadaPadraoId).filter(java.util.Objects::nonNull).collect(java.util.stream.Collectors.toSet());
        Map<UUID, String> vendorNames = vendorIds.isEmpty() ? Map.of()
            : terceirizadaRepository.findAllById(vendorIds).stream()
                .collect(java.util.stream.Collectors.toMap(EmpresaTerceirizada::getId, EmpresaTerceirizada::getNome));

        return PageResponse.from(pageResult.map(i -> InstrumentoResponse.from(
            i,
            deptoNames.get(i.getDepartamentoId()),
            i.getTerceirizadaPadraoId() != null ? vendorNames.get(i.getTerceirizadaPadraoId()) : null
        )));
    }

    @Transactional(readOnly = true)
    public InstrumentoResponse getById(UUID id, AuthenticatedActor actor) {
        Instrumento entity = findOrThrow(id);
        if (!actor.canAccessFilial(entity.getFilialId())) {
            throw new AccessScopeDeniedException("Consulta de instrumento fora da filial autorizada.");
        }
        return toResponse(entity);
    }

    @Transactional
    public InstrumentoResponse update(UUID id, UpdateInstrumentoRequest request, AuthenticatedActor actor) {
        Instrumento entity = findOrThrow(id);
        if (!actor.canAccessFilial(entity.getFilialId())) {
            throw new AccessScopeDeniedException("Alteração de instrumento fora da filial autorizada.");
        }

        boolean wasActive = entity.isAtivo();
        if (request.ativo() != null && !request.ativo() && !actor.isAdmin()) {
            throw new AccessScopeDeniedException("Apenas administradores podem inativar instrumentos.");
        }

        UUID newDepartamentoId = request.departamentoId() != null ? request.departamentoId() : entity.getDepartamentoId();
        Departamento depto = validateDepartamentoForFilial(newDepartamentoId, entity.getFilialId());

        UUID newVendorId = request.terceirizadaPadraoId() != null ? request.terceirizadaPadraoId() : entity.getTerceirizadaPadraoId();
        EmpresaTerceirizada vendor = validateTerceirizadaIfPresent(newVendorId);

        if (request.tag() != null) {
            String normalizedTag = request.tag().trim().toUpperCase(Locale.ROOT);
            if (repository.existsByFilialIdAndTagIgnoreCaseAndIdNot(entity.getFilialId(), normalizedTag, id)) {
                throw new DuplicateResourceException("tag", "Já existe outro instrumento com esta TAG nesta filial.");
            }
            entity.setTag(normalizedTag);
        }

        Double newRangeIni = request.rangeInicial() != null ? request.rangeInicial() : entity.getRangeInicial();
        Double newRangeFim = request.rangeFinal() != null ? request.rangeFinal() : entity.getRangeFinal();
        Double newFaixaIni = request.faixaUsoInicial() != null ? request.faixaUsoInicial() : entity.getFaixaUsoInicial();
        Double newFaixaFim = request.faixaUsoFinal() != null ? request.faixaUsoFinal() : entity.getFaixaUsoFinal();
        validateIntervals(newRangeIni, newRangeFim, newFaixaIni, newFaixaFim);

        FrequenciaCalibracao newFreq = request.frequencia() != null ? request.frequencia() : entity.getFrequencia();
        Integer requestedDays = request.periodicidadeDias() != null
            ? request.periodicidadeDias()
            : (request.frequencia() != null && request.frequencia() != FrequenciaCalibracao.PERSONALIZADA
                ? request.frequencia().getDefaultDays()
                : entity.getPeriodicidadeDias());
        int resolvedDays = resolvePeriodicidadeDias(newFreq, requestedDays);

        entity.setDepartamentoId(newDepartamentoId);
        entity.setTerceirizadaPadraoId(newVendorId);
        if (request.tagAnterior() != null) entity.setTagAnterior(request.tagAnterior());
        if (request.corEtiqueta() != null) entity.setCorEtiqueta(request.corEtiqueta());
        if (request.nome() != null) entity.setNome(request.nome());
        if (request.localizacao() != null) entity.setLocalizacao(request.localizacao());
        if (request.equipamentoAssociado() != null) entity.setEquipamentoAssociado(request.equipamentoAssociado());
        if (request.descricao() != null) entity.setDescricao(request.descricao());
        entity.setRangeInicial(newRangeIni);
        entity.setRangeFinal(newRangeFim);
        entity.setFaixaUsoInicial(newFaixaIni);
        entity.setFaixaUsoFinal(newFaixaFim);
        if (request.unidadeMedida() != null) entity.setUnidadeMedida(request.unidadeMedida());
        if (request.classificacao() != null) entity.setClassificacao(request.classificacao());
        if (request.equipamentoCritico() != null) entity.setEquipamentoCritico(request.equipamentoCritico());
        entity.setFrequencia(newFreq);
        entity.setPeriodicidadeDias(resolvedDays);
        if (request.numeroSap() != null) entity.setNumeroSap(request.numeroSap());
        if (request.numeroPlano() != null) entity.setNumeroPlano(request.numeroPlano());
        if (request.agendamentoAutomatico() != null) entity.setAgendamentoAutomatico(request.agendamentoAutomatico());
        if (request.ativo() != null) entity.setAtivo(request.ativo());

        Instrumento saved = repository.saveAndFlush(entity);
        EquipmentEventType eventType = (wasActive && !saved.isAtivo())
            ? EquipmentEventType.InstrumentDeactivated
            : EquipmentEventType.InstrumentUpdated;
        publish(eventType, saved, depto.getNome());
        return InstrumentoResponse.from(saved, depto.getNome(), vendor != null ? vendor.getNome() : null);
    }

    @Transactional
    public void deactivate(UUID id, AuthenticatedActor actor) {
        if (!actor.isAdmin()) {
            throw new AccessScopeDeniedException("Apenas administradores podem inativar instrumentos.");
        }
        Instrumento entity = findOrThrow(id);
        if (!actor.canAccessFilial(entity.getFilialId())) {
            throw new AccessScopeDeniedException("Inativação de instrumento fora da filial autorizada.");
        }
        if (!entity.isAtivo()) {
            return;
        }
        entity.setAtivo(false);
        Instrumento saved = repository.saveAndFlush(entity);
        String deptoNome = departamentoRepository.findById(saved.getDepartamentoId())
            .map(Departamento::getNome).orElse(null);
        publish(EquipmentEventType.InstrumentDeactivated, saved, deptoNome);
    }

    private InstrumentoResponse toResponse(Instrumento i) {
        String deptoNome = departamentoRepository.findById(i.getDepartamentoId())
            .map(Departamento::getNome).orElse(null);
        String vendorNome = i.getTerceirizadaPadraoId() == null ? null
            : terceirizadaRepository.findById(i.getTerceirizadaPadraoId())
                .map(EmpresaTerceirizada::getNome).orElse(null);
        return InstrumentoResponse.from(i, deptoNome, vendorNome);
    }

    private Departamento validateDepartamentoForFilial(UUID departamentoId, UUID filialId) {
        Departamento depto = departamentoRepository.findById(departamentoId)
            .orElseThrow(() -> new BusinessRuleViolationException("departamentoId", "Departamento informado não existe."));
        if (!depto.isAtivo()) {
            throw new BusinessRuleViolationException("departamentoId", "Departamento informado está inativo.");
        }
        if (!depto.getFilialId().equals(filialId)) {
            throw new BusinessRuleViolationException("departamentoId", "Departamento informado pertence a outra filial.");
        }
        return depto;
    }

    private EmpresaTerceirizada validateTerceirizadaIfPresent(UUID terceirizadaId) {
        if (terceirizadaId == null) {
            return null;
        }
        EmpresaTerceirizada vendor = terceirizadaRepository.findById(terceirizadaId)
            .orElseThrow(() -> new BusinessRuleViolationException("terceirizadaPadraoId", "Empresa terceirizada não existe."));
        if (!vendor.isAtivo()) {
            throw new BusinessRuleViolationException("terceirizadaPadraoId", "Empresa terceirizada informada está inativa.");
        }
        return vendor;
    }

    private void validateIntervals(Double rangeIni, Double rangeFim, Double faixaIni, Double faixaFim) {
        if (rangeIni != null && rangeFim != null && rangeIni > rangeFim) {
            throw new BusinessRuleViolationException("rangeInicial", "rangeInicial não pode ser maior que rangeFinal.");
        }
        if (faixaIni != null && faixaFim != null && faixaIni > faixaFim) {
            throw new BusinessRuleViolationException("faixaUsoInicial", "faixaUsoInicial não pode ser maior que faixaUsoFinal.");
        }
    }

    private int resolvePeriodicidadeDias(FrequenciaCalibracao frequencia, Integer informedDays) {
        Integer days = informedDays != null ? informedDays : frequencia.getDefaultDays();
        if (days == null || days < 1 || days > 3650) {
            throw new BusinessRuleViolationException(
                "periodicidadeDias",
                "Periodicidade em dias deve estar entre 1 e 3650 (obrigatória para frequência PERSONALIZADA)."
            );
        }
        return days;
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

    private Instrumento findOrThrow(UUID id) {
        return repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Instrumento não encontrado."));
    }

    private void publish(EquipmentEventType type, Instrumento saved, String deptoNome) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", saved.getId());
        payload.put("filialId", saved.getFilialId());
        payload.put("departamentoId", saved.getDepartamentoId());
        payload.put("departamentoNome", deptoNome);
        payload.put("terceirizadaPadraoId", saved.getTerceirizadaPadraoId());
        payload.put("tag", saved.getTag());
        payload.put("nome", saved.getNome());
        payload.put("localizacao", saved.getLocalizacao());
        payload.put("unidadeMedida", saved.getUnidadeMedida());
        payload.put("classificacao", saved.getClassificacao().name());
        payload.put("equipamentoCritico", saved.isEquipamentoCritico());
        payload.put("frequencia", saved.getFrequencia().name());
        payload.put("periodicidadeDias", saved.getPeriodicidadeDias());
        payload.put("agendamentoAutomatico", saved.isAgendamentoAutomatico());
        payload.put("ativo", saved.isAtivo());
        payload.put("updatedAt", saved.getUpdatedAt());

        eventPublisher.publishEvent(new EquipmentEventMessage(
            EquipmentTopic.INSTRUMENTS,
            saved.getId().toString(),
            EquipmentDomainEvent.of(type, payload)
        ));
    }
}
