package com.fabrica.equipment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpsertParametroValorRequest(
    @NotBlank(message = "Filial é obrigatória ('-1' para global).")
    @Size(max = 64)
    String filialId,

    @NotBlank(message = "Valor do parâmetro é obrigatório.")
    @Size(max = 255)
    String valor
) {
}
