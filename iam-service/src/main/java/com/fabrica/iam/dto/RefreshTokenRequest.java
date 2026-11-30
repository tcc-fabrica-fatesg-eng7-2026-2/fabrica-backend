package com.fabrica.iam.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RefreshTokenRequest(
    @NotBlank(message = "Refresh token é obrigatório.")
    @Size(min = 10, message = "Refresh token inválido.")
    String refreshToken
) {
}
