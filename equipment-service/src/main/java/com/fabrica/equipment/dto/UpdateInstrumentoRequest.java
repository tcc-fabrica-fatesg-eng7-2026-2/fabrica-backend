package com.fabrica.equipment.dto;

import com.fabrica.equipment.domain.ClassificacaoInstrumento;
import com.fabrica.equipment.domain.FrequenciaCalibracao;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record UpdateInstrumentoRequest(
    UUID departamentoId,
    UUID terceirizadaPadraoId,

    @Size(min = 2, max = 60)
    String tag,

    @Size(max = 60)
    String tagAnterior,

    @Size(max = 30)
    String corEtiqueta,

    @Size(min = 2, max = 180)
    String nome,

    @Size(min = 2, max = 180)
    String localizacao,

    @Size(max = 180)
    String equipamentoAssociado,

    @Size(max = 1000)
    String descricao,

    Double rangeInicial,
    Double rangeFinal,
    Double faixaUsoInicial,
    Double faixaUsoFinal,

    @Size(min = 1, max = 30)
    String unidadeMedida,

    ClassificacaoInstrumento classificacao,
    Boolean equipamentoCritico,
    FrequenciaCalibracao frequencia,

    @Min(value = 1, message = "Periodicidade mínima é 1 dia.")
    @Max(value = 3650, message = "Periodicidade máxima é 3650 dias.")
    Integer periodicidadeDias,

    @Size(max = 60)
    String numeroSap,

    @Size(max = 60)
    String numeroPlano,

    Boolean agendamentoAutomatico,
    Boolean ativo
) {
}
