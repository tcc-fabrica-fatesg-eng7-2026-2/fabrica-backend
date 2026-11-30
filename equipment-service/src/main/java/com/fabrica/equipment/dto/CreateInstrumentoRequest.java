package com.fabrica.equipment.dto;

import com.fabrica.equipment.domain.ClassificacaoInstrumento;
import com.fabrica.equipment.domain.FrequenciaCalibracao;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record CreateInstrumentoRequest(
    @NotNull(message = "Filial é obrigatória.")
    UUID filialId,

    @NotNull(message = "Departamento é obrigatório.")
    UUID departamentoId,

    UUID terceirizadaPadraoId,

    @NotBlank(message = "TAG é obrigatória.")
    @Size(min = 2, max = 60, message = "TAG deve ter entre 2 e 60 caracteres.")
    String tag,

    @Size(max = 60)
    String tagAnterior,

    @Size(max = 30)
    String corEtiqueta,

    @NotBlank(message = "Nome do instrumento é obrigatório.")
    @Size(min = 2, max = 180)
    String nome,

    @NotBlank(message = "Localização é obrigatória.")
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

    @NotBlank(message = "Unidade de medida é obrigatória.")
    @Size(min = 1, max = 30)
    String unidadeMedida,

    @NotNull(message = "Classificação é obrigatória.")
    ClassificacaoInstrumento classificacao,

    @NotNull(message = "Indicador de criticidade é obrigatório.")
    Boolean equipamentoCritico,

    @NotNull(message = "Frequência é obrigatória.")
    FrequenciaCalibracao frequencia,

    @Min(value = 1, message = "Periodicidade mínima é 1 dia.")
    @Max(value = 3650, message = "Periodicidade máxima é 3650 dias.")
    Integer periodicidadeDias,

    @Size(max = 60)
    String numeroSap,

    @Size(max = 60)
    String numeroPlano,

    @NotNull(message = "Flag de agendamento automático é obrigatória.")
    Boolean agendamentoAutomatico
) {
}
