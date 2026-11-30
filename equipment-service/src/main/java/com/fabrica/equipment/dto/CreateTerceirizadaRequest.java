package com.fabrica.equipment.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateTerceirizadaRequest(
    @NotBlank(message = "Nome é obrigatório.")
    @Size(min = 2, max = 180, message = "Nome deve ter entre 2 e 180 caracteres.")
    String nome,

    @NotBlank(message = "CNPJ é obrigatório.")
    @Size(min = 14, max = 18, message = "CNPJ deve conter 14 dígitos.")
    String cnpj,

    @Email(message = "E-mail inválido.")
    @Size(max = 180, message = "E-mail deve ter no máximo 180 caracteres.")
    String emailContato,

    @Size(max = 30, message = "Telefone deve ter no máximo 30 caracteres.")
    String telefoneContato,

    @Size(max = 64, message = "Código externo deve ter no máximo 64 caracteres.")
    String codigoExterno
) {
}
