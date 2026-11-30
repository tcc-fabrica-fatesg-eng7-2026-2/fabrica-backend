package com.fabrica.scheduling.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.UUID;

public record CreateAgendamentoRequest(
    @NotNull(message = "Instrumento é obrigatório.")
    UUID instrumentoId,

    UUID terceirizadaId,

    @NotNull(message = "Data prevista é obrigatória.")
    LocalDate dataPrevista,

    Boolean enviarImediatamente,

    @Size(max = 1000)
    String observacao
) {
}
