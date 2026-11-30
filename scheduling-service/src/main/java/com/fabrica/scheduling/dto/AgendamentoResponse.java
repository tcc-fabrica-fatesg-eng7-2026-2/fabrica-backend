package com.fabrica.scheduling.dto;

import com.fabrica.scheduling.domain.AgendamentoCalibracao;
import com.fabrica.scheduling.domain.StatusAgendamento;
import com.fabrica.scheduling.domain.TipoOrigemAgendamento;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record AgendamentoResponse(
    UUID id,
    UUID filialId,
    UUID instrumentoId,
    String instrumentoTag,
    String instrumentoNome,
    UUID terceirizadaId,
    String terceirizadaNome,
    TipoOrigemAgendamento tipoOrigem,
    StatusAgendamento status,
    LocalDate dataPrevista,
    UUID aprovadoPorInstrumentadorId,
    Instant aprovadoEm,
    String externalCalibrationId,
    String externalEquipmentId,
    String motivoFalha,
    String motivoCancelamento,
    String observacao,
    Instant createdAt,
    Instant updatedAt
) {
    public static AgendamentoResponse from(AgendamentoCalibracao a, String tag, String instNome, String vendorNome) {
        return new AgendamentoResponse(
            a.getId(), a.getFilialId(), a.getInstrumentoId(), tag, instNome,
            a.getTerceirizadaId(), vendorNome, a.getTipoOrigem(), a.getStatus(),
            a.getDataPrevista(), a.getAprovadoPorInstrumentadorId(), a.getAprovadoEm(),
            a.getExternalCalibrationId(), a.getExternalEquipmentId(),
            a.getMotivoFalha(), a.getMotivoCancelamento(), a.getObservacao(),
            a.getCreatedAt(), a.getUpdatedAt()
        );
    }
}
