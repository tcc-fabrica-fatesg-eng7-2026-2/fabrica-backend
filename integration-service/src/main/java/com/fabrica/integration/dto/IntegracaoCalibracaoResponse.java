package com.fabrica.integration.dto;

import com.fabrica.integration.domain.IntegracaoCalibracao;
import com.fabrica.integration.domain.StatusIntegracao;

import java.time.Instant;
import java.util.UUID;

public record IntegracaoCalibracaoResponse(
    UUID id,
    UUID agendamentoId,
    UUID filialId,
    UUID instrumentoId,
    String instrumentoTag,
    String externalEquipmentId,
    String externalCalibrationId,
    StatusIntegracao status,
    int tentativas,
    String ultimoErro,
    String numeroCertificadoColetado,
    Instant ultimaConsultaEm,
    Instant coletadoEm,
    Instant createdAt,
    Instant updatedAt
) {
    public static IntegracaoCalibracaoResponse from(IntegracaoCalibracao e) {
        return new IntegracaoCalibracaoResponse(
            e.getId(),
            e.getAgendamentoId(),
            e.getFilialId(),
            e.getInstrumentoId(),
            e.getInstrumentoTag(),
            e.getExternalEquipmentId(),
            e.getExternalCalibrationId(),
            e.getStatus(),
            e.getTentativas(),
            e.getUltimoErro(),
            e.getNumeroCertificadoColetado(),
            e.getUltimaConsultaEm(),
            e.getColetadoEm(),
            e.getCreatedAt(),
            e.getUpdatedAt()
        );
    }
}
