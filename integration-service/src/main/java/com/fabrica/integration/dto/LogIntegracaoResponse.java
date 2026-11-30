package com.fabrica.integration.dto;

import com.fabrica.integration.domain.LogIntegracao;
import com.fabrica.integration.domain.TipoOperacaoIntegracao;

import java.time.Instant;
import java.util.UUID;

public record LogIntegracaoResponse(
    UUID id,
    UUID filialId,
    UUID agendamentoId,
    TipoOperacaoIntegracao tipoOperacao,
    boolean sucesso,
    Integer codigoStatusExterno,
    String mensagem,
    Instant ocorridoEm
) {
    public static LogIntegracaoResponse from(LogIntegracao e) {
        return new LogIntegracaoResponse(
            e.getId(),
            e.getFilialId(),
            e.getAgendamentoId(),
            e.getTipoOperacao(),
            e.isSucesso(),
            e.getCodigoStatusExterno(),
            e.getMensagem(),
            e.getOcorridoEm()
        );
    }
}
