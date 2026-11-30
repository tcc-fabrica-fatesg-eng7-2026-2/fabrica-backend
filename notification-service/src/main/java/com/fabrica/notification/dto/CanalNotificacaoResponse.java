package com.fabrica.notification.dto;

import com.fabrica.notification.domain.CanalNotificacao;
import com.fabrica.notification.domain.TipoCanalConfig;

import java.time.Instant;
import java.util.UUID;

public record CanalNotificacaoResponse(
    UUID id,
    UUID filialId,
    TipoCanalConfig tipo,
    String nome,
    String destinoSanitizado,
    boolean possuiSegredo,
    String segredoMascarado,
    String eventosHabilitados,
    boolean ativo,
    Instant createdAt,
    Instant updatedAt
) {
    public static CanalNotificacaoResponse from(CanalNotificacao c) {
        boolean hasSecret = c.getSegredoHeader() != null && !c.getSegredoHeader().isBlank();
        return new CanalNotificacaoResponse(
            c.getId(),
            c.getFilialId(),
            c.getTipo(),
            c.getNome(),
            sanitizeDestination(c.getDestino()),
            hasSecret,
            hasSecret ? "***" : null,
            c.getEventosHabilitados(),
            c.isAtivo(),
            c.getCreatedAt(),
            c.getUpdatedAt()
        );
    }

    public static String sanitizeDestination(String raw) {
        if (raw == null) return null;
        int qIdx = raw.indexOf('?');
        return qIdx >= 0 ? raw.substring(0, qIdx) + "?***" : raw;
    }
}
