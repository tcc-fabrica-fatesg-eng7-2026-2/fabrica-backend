package com.fabrica.scheduling.dto;

import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record UpdateCronogramaRequest(
    LocalDate dataUltimaCalibracao,
    LocalDate dataProximaCalibracao,
    @Size(max = 80) String ultimoNumeroCertificado
) {
}
