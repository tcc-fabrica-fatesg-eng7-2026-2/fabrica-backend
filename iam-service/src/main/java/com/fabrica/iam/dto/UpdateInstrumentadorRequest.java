package com.fabrica.iam.dto;

import com.fabrica.iam.domain.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;

public record UpdateInstrumentadorRequest(
    @Size(min = 2, max = 150, message = "Nome deve ter entre 2 e 150 caracteres.")
    String nome,

    @Size(min = 2, max = 40, message = "Matrícula deve ter entre 2 e 40 caracteres.")
    String matricula,

    @Email(message = "E-mail inválido.")
    @Size(max = 180, message = "E-mail deve ter no máximo 180 caracteres.")
    String email,

    @Size(max = 30, message = "Telefone deve ter no máximo 30 caracteres.")
    String telefone,

    @Size(min = 6, max = 100, message = "Senha deve ter entre 6 e 100 caracteres.")
    String senha,

    Role role,

    @Size(min = 1, max = 64, message = "Filial deve ter entre 1 e 64 caracteres.")
    String filialId,

    Boolean ativo
) {
}
