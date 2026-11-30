package com.fabrica.scheduling.dto;

import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.UUID;

public record AprovarAgendamentoRequest(
    UUID terceirizadaId,
    LocalDate dataPrevista,
    @Size(max = 1000) String observacao
) {
}
