package com.fabrica.notification.dto;

import com.fabrica.notification.domain.CanalTipo;
import com.fabrica.notification.domain.Notificacao;
import com.fabrica.notification.domain.StatusNotificacao;

import java.time.Instant;
import java.util.UUID;

public record NotificacaoResponse(
    UUID id,
    UUID filialId,
    UUID eventoOrigemId,
    String tipoEvento,
    CanalTipo canal,
    String destinatario,
    String assunto,
    String corpoResumo,
    StatusNotificacao status,
    int tentativas,
    String ultimoErro,
    Instant enviadoEm,
    Instant createdAt
) {
    public static NotificacaoResponse from(Notificacao n) {
        return new NotificacaoResponse(
            n.getId(), n.getFilialId(), n.getEventoOrigemId(), n.getTipoEvento(), n.getCanal(),
            n.getDestinatario(), n.getAssunto(), n.getCorpoResumo(), n.getStatus(),
            n.getTentativas(), n.getUltimoErro(), n.getEnviadoEm(), n.getCreatedAt()
        );
    }
}
