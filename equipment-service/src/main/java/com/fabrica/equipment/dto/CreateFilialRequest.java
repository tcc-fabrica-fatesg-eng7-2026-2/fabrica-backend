package com.fabrica.equipment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateFilialRequest(
    @NotBlank(message = "Nome da filial é obrigatório.")
    @Size(min = 2, max = 150, message = "Nome deve ter entre 2 e 150 caracteres.")
    String nome,

    @NotBlank(message = "CNPJ é obrigatório.")
    @Size(min = 14, max = 18, message = "CNPJ deve conter 14 dígitos.")
    String cnpj,

    @Size(max = 255, message = "Endereço deve ter no máximo 255 caracteres.")
    String endereco
) {
}
