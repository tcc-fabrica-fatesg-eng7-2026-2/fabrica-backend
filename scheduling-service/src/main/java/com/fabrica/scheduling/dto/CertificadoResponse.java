package com.fabrica.scheduling.dto;

import com.fabrica.scheduling.domain.CertificadoCalibracao;
import com.fabrica.scheduling.domain.StatusValidacaoCertificado;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record CertificadoResponse(
    UUID id,
    UUID filialId,
    UUID agendamentoId,
    UUID instrumentoId,
    String instrumentoTag,
    String numeroCertificado,
    String numeroCertificadoAnterior,
    LocalDate dataCalibracao,
    LocalDate dataEmissaoCertificado,
    String conformidadeExterna,
    String urlPdfExterno,
    String downloadPdfPath,
    Double erroMaximoEncontrado,
    String pontoMaiorErro,
    Double erro,
    Double erroMaximoAceitavel,
    String unidadeMedida,
    Boolean requerCorrecao,
    StatusValidacaoCertificado statusValidacao,
    UUID validadoPorInstrumentadorId,
    String validadoPorNome,
    Instant validadoEm,
    UUID agendamentoCorretivoId,
    String observacao,
    Instant createdAt,
    Instant updatedAt
) {
    public static CertificadoResponse from(CertificadoCalibracao c, String instrumentoTag) {
        return from(c, instrumentoTag, null);
    }

    public static CertificadoResponse from(CertificadoCalibracao c, String instrumentoTag, UUID agendamentoCorretivoId) {
        String downloadPdfPath = c.getAgendamentoId() != null
            ? "/api/v1/integracoes/" + c.getAgendamentoId() + "/certificado/pdf"
            : null;
        return new CertificadoResponse(
            c.getId(), c.getFilialId(), c.getAgendamentoId(), c.getInstrumentoId(), instrumentoTag,
            c.getNumeroCertificado(), c.getNumeroCertificadoAnterior(), c.getDataCalibracao(),
            c.getDataEmissaoCertificado(), c.getConformidadeExterna(), c.getUrlPdfExterno(), downloadPdfPath,
            c.getErroMaximoEncontrado(), c.getPontoMaiorErro(), c.getErro(), c.getErroMaximoAceitavel(),
            c.getUnidadeMedida(), c.getRequerCorrecao(), c.getStatusValidacao(),
            c.getValidadoPorInstrumentadorId(), c.getValidadoPorNome(), c.getValidadoEm(), agendamentoCorretivoId,
            c.getObservacao(), c.getCreatedAt(), c.getUpdatedAt()
        );
    }
}
