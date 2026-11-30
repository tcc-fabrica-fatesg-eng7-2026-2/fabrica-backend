package com.fabrica.equipment.dto;

import jakarta.validation.constraints.Size;

public record UpdateDepartamentoRequest(
    @Size(min = 2, max = 120, message = "Nome deve ter entre 2 e 120 caracteres.")
    String nome,

    @Size(max = 30, message = "Código deve ter no máximo 30 caracteres.")
    String codigo,

    @Size(max = 500, message = "Descrição deve ter no máximo 500 caracteres.")
    String descricao,

    Boolean ativo
) {
}
