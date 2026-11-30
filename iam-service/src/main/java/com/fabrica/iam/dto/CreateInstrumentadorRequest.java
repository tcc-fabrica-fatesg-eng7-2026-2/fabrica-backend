package com.fabrica.iam.dto;

import com.fabrica.iam.domain.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateInstrumentadorRequest(
    @NotBlank(message = "Nome é obrigatório.")
    @Size(min = 2, max = 150, message = "Nome deve ter entre 2 e 150 caracteres.")
    String nome,

    @NotBlank(message = "Matrícula é obrigatória.")
    @Size(min = 2, max = 40, message = "Matrícula deve ter entre 2 e 40 caracteres.")
    String matricula,

    @NotBlank(message = "E-mail é obrigatório.")
    @Email(message = "E-mail inválido.")
    @Size(max = 180, message = "E-mail deve ter no máximo 180 caracteres.")
    String email,

    @Size(max = 30, message = "Telefone deve ter no máximo 30 caracteres.")
    String telefone,

    @NotBlank(message = "Login é obrigatório.")
    @Size(min = 3, max = 80, message = "Login deve ter entre 3 e 80 caracteres.")
    String login,

    @NotBlank(message = "Senha é obrigatória.")
    @Size(min = 6, max = 100, message = "Senha deve ter entre 6 e 100 caracteres.")
    String senha,

    @NotNull(message = "Perfil (role) é obrigatório.")
    Role role,

    @NotBlank(message = "Filial é obrigatória.")
    @Size(max = 64, message = "Filial deve ter no máximo 64 caracteres.")
    String filialId
) {
}
