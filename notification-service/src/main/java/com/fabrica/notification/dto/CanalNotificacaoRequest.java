package com.fabrica.notification.dto;

import com.fabrica.notification.domain.TipoCanalConfig;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record CanalNotificacaoRequest(
    @NotNull(message = "filialId é obrigatório.")
    UUID filialId,

    @NotNull(message = "tipo é obrigatório (WEBHOOK ou EMAIL_EXTRA).")
    TipoCanalConfig tipo,

    @NotBlank(message = "nome é obrigatório.")
    @Size(max = 120)
    String nome,

    @NotBlank(message = "destino é obrigatório.")
    @Size(max = 500)
    String destino,

    @Size(max = 255)
    String segredoHeader,

    @Size(max = 300)
    String eventosHabilitados
) {
}
