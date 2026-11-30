package com.fabrica.iam.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(
    @NotBlank(message = "Login é obrigatório.")
    @Size(min = 3, max = 80, message = "Login deve ter entre 3 e 80 caracteres.")
    String login,

    @NotBlank(message = "Senha é obrigatória.")
    @Size(min = 6, max = 100, message = "Senha deve ter entre 6 e 100 caracteres.")
    String senha
) {
}
