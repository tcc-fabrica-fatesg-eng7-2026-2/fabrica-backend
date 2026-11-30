package com.fabrica.equipment.service;

import com.fabrica.equipment.domain.ParametroListaValores;
import com.fabrica.equipment.domain.ParametroMetadado;
import com.fabrica.equipment.domain.ParametroValor;
import com.fabrica.equipment.domain.TipoValor;
import com.fabrica.equipment.dto.ParametroResolvedResponse;
import com.fabrica.equipment.dto.UpsertParametroValorRequest;
import com.fabrica.equipment.exception.AccessScopeDeniedException;
import com.fabrica.equipment.exception.BusinessRuleViolationException;
import com.fabrica.equipment.exception.ResourceNotFoundException;
import com.fabrica.equipment.messaging.EquipmentDomainEvent;
import com.fabrica.equipment.messaging.EquipmentEventMessage;
import com.fabrica.equipment.messaging.EquipmentEventType;
import com.fabrica.equipment.messaging.EquipmentTopic;
import com.fabrica.equipment.repository.ParametroListaValoresRepository;
import com.fabrica.equipment.repository.ParametroMetadadoRepository;
import com.fabrica.equipment.repository.ParametroValorRepository;
import com.fabrica.equipment.security.AuthenticatedActor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class ParametroService {

    public static final String KEY_DIAS_ANTECEDENCIA = "DIAS_ANTECEDENCIA_AVISO";

    private final ParametroMetadadoRepository metadadoRepository;
    private final ParametroValorRepository valorRepository;
    private final ParametroListaValoresRepository listaValoresRepository;
    private final ApplicationEventPublisher eventPublisher;

    public ParametroService(
        ParametroMetadadoRepository metadadoRepository,
        ParametroValorRepository valorRepository,
        ParametroListaValoresRepository listaValoresRepository,
        ApplicationEventPublisher eventPublisher
    ) {
        this.metadadoRepository = metadadoRepository;
        this.valorRepository = valorRepository;
        this.listaValoresRepository = listaValoresRepository;
        this.eventPublisher = eventPublisher;
    }

    @Transactional(readOnly = true)
    public List<ParametroResolvedResponse> listResolved(String filialId, AuthenticatedActor actor) {
        String targetFilial = resolveFilialForRead(filialId, actor);
        return metadadoRepository.findAll().stream()
            .map(meta -> resolveParametro(meta, targetFilial))
            .toList();
    }

    @Transactional
    public ParametroResolvedResponse upsert(String chave, UpsertParametroValorRequest request, AuthenticatedActor actor) {
        if (!actor.isAdmin()) {
            throw new AccessScopeDeniedException("Apenas administradores podem alterar parâmetros operacionais.");
        }

        ParametroMetadado meta = metadadoRepository.findById(chave)
            .orElseThrow(() -> new ResourceNotFoundException("Parâmetro não encontrado: " + chave));

        String targetFilial = request.filialId().trim();
        if (AuthenticatedActor.GLOBAL_FILIAL_ID.equals(targetFilial)) {
            if (!actor.isGlobalAdmin()) {
                throw new AccessScopeDeniedException("Apenas administradores globais podem alterar parâmetros globais.");
            }
        } else {
            if (!meta.isPorFilial()) {
                throw new BusinessRuleViolationException("filialId", "Este parâmetro não permite sobrescrita por filial.");
            }
            if (!actor.isGlobalAdmin() && !actor.filialId().equals(targetFilial)) {
                throw new AccessScopeDeniedException("Não é permitido alterar parâmetro de outra filial.");
            }
        }

        String valor = request.valor().trim();
        List<String> allowed = listaValoresRepository.findByParametro_Chave(chave).stream()
            .map(ParametroListaValores::getValorPermitido)
            .toList();
        validateValueAgainstType(chave, meta.getTipoValor(), valor, allowed);

        ParametroValor entity = valorRepository.findByParametro_ChaveAndFilialId(chave, targetFilial)
            .orElseGet(() -> new ParametroValor(meta, targetFilial, valor));
        entity.setValor(valor);
        valorRepository.saveAndFlush(entity);

        String eventFilial = AuthenticatedActor.GLOBAL_FILIAL_ID.equals(targetFilial) ? "GLOBAL" : targetFilial;
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("chave", chave);
        payload.put("filialId", eventFilial);
        payload.put("valor", valor);
        payload.put("updatedAt", Instant.now().toString());
        eventPublisher.publishEvent(new EquipmentEventMessage(
            EquipmentTopic.PARAMETERS,
            chave + ":" + eventFilial,
            EquipmentDomainEvent.of(EquipmentEventType.ParameterUpdated, payload)
        ));

        return new ParametroResolvedResponse(
            meta.getChave(),
            meta.getDescricao(),
            meta.getTipoValor(),
            meta.isPorFilial(),
            targetFilial,
            valor,
            allowed
        );
    }

    private ParametroResolvedResponse resolveParametro(ParametroMetadado meta, String requestedFilial) {
        List<String> allowed = listaValoresRepository.findByParametro_Chave(meta.getChave()).stream()
            .map(ParametroListaValores::getValorPermitido)
            .toList();

        Optional<ParametroValor> resolved = Optional.empty();
        if (meta.isPorFilial() && requestedFilial != null && !AuthenticatedActor.GLOBAL_FILIAL_ID.equals(requestedFilial)) {
            resolved = valorRepository.findByParametro_ChaveAndFilialId(meta.getChave(), requestedFilial);
        }
        if (resolved.isEmpty()) {
            resolved = valorRepository.findByParametro_ChaveAndFilialId(meta.getChave(), AuthenticatedActor.GLOBAL_FILIAL_ID);
        }

        String effectiveFilial = resolved.map(ParametroValor::getFilialId).orElse(AuthenticatedActor.GLOBAL_FILIAL_ID);
        String effectiveValor = resolved.map(ParametroValor::getValor).orElse("");

        return new ParametroResolvedResponse(
            meta.getChave(),
            meta.getDescricao(),
            meta.getTipoValor(),
            meta.isPorFilial(),
            effectiveFilial,
            effectiveValor,
            allowed
        );
    }

    private String resolveFilialForRead(String requestedFilial, AuthenticatedActor actor) {
        if (actor.isGlobalAdmin()) {
            return (requestedFilial == null || requestedFilial.isBlank())
                ? AuthenticatedActor.GLOBAL_FILIAL_ID
                : requestedFilial.trim();
        }
        if (requestedFilial != null && !requestedFilial.isBlank()
            && !AuthenticatedActor.GLOBAL_FILIAL_ID.equals(requestedFilial.trim())
            && !actor.filialId().equals(requestedFilial.trim())) {
            throw new AccessScopeDeniedException("Consulta de parâmetros de outra filial não permitida.");
        }
        return actor.filialId();
    }

    private void validateValueAgainstType(String chave, TipoValor tipo, String valor, List<String> allowed) {
        if (KEY_DIAS_ANTECEDENCIA.equalsIgnoreCase(chave)) {
            try {
                int parsed = Integer.parseInt(valor);
                if (parsed <= 0) {
                    throw new BusinessRuleViolationException("valor", "DIAS_ANTECEDENCIA_AVISO deve ser um número inteiro maior que zero.");
                }
            } catch (NumberFormatException ex) {
                throw new BusinessRuleViolationException("valor", "DIAS_ANTECEDENCIA_AVISO deve ser um número inteiro maior que zero.");
            }
            return;
        }
        switch (tipo) {
            case NUMERO -> {
                try {
                    Double.parseDouble(valor);
                } catch (NumberFormatException ex) {
                    throw new BusinessRuleViolationException("valor", "Valor deve ser numérico válido.");
                }
            }
            case BOOLEAN -> {
                if (!"true".equalsIgnoreCase(valor) && !"false".equalsIgnoreCase(valor)) {
                    throw new BusinessRuleViolationException("valor", "Valor deve ser booleano ('true' ou 'false').");
                }
            }
            case LISTA -> {
                if (!allowed.contains(valor)) {
                    throw new BusinessRuleViolationException(
                        "valor",
                        "Valor não permitido. Valores aceitos: " + allowed
                    );
                }
            }
            case TEXTO -> {
                if (valor.isBlank()) {
                    throw new BusinessRuleViolationException("valor", "Valor de texto não pode estar vazio.");
                }
            }
        }
    }
}
