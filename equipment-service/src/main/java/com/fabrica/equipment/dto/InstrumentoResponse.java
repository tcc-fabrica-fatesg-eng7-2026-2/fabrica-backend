package com.fabrica.equipment.dto;

import com.fabrica.equipment.domain.ClassificacaoInstrumento;
import com.fabrica.equipment.domain.FrequenciaCalibracao;
import com.fabrica.equipment.domain.Instrumento;

import java.time.Instant;
import java.util.UUID;

public record InstrumentoResponse(
    UUID id,
    UUID filialId,
    UUID departamentoId,
    String departamentoNome,
    UUID terceirizadaPadraoId,
    String terceirizadaPadraoNome,
    String tag,
    String tagAnterior,
    String corEtiqueta,
    String nome,
    String localizacao,
    String equipamentoAssociado,
    String descricao,
    Double rangeInicial,
    Double rangeFinal,
    Double faixaUsoInicial,
    Double faixaUsoFinal,
    String unidadeMedida,
    ClassificacaoInstrumento classificacao,
    boolean equipamentoCritico,
    FrequenciaCalibracao frequencia,
    Integer periodicidadeDias,
    String numeroSap,
    String numeroPlano,
    boolean agendamentoAutomatico,
    boolean ativo,
    Instant createdAt,
    Instant updatedAt
) {
    public static InstrumentoResponse from(Instrumento i, String departamentoNome, String terceirizadaNome) {
        return new InstrumentoResponse(
            i.getId(),
            i.getFilialId(),
            i.getDepartamentoId(),
            departamentoNome,
            i.getTerceirizadaPadraoId(),
            terceirizadaNome,
            i.getTag(),
            i.getTagAnterior(),
            i.getCorEtiqueta(),
            i.getNome(),
            i.getLocalizacao(),
            i.getEquipamentoAssociado(),
            i.getDescricao(),
            i.getRangeInicial(),
            i.getRangeFinal(),
            i.getFaixaUsoInicial(),
            i.getFaixaUsoFinal(),
            i.getUnidadeMedida(),
            i.getClassificacao(),
            i.isEquipamentoCritico(),
            i.getFrequencia(),
            i.getPeriodicidadeDias(),
            i.getNumeroSap(),
            i.getNumeroPlano(),
            i.isAgendamentoAutomatico(),
            i.isAtivo(),
            i.getCreatedAt(),
            i.getUpdatedAt()
        );
    }
}
