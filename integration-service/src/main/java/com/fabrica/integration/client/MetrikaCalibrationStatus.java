package com.fabrica.integration.client;

import java.time.LocalDate;

public record MetrikaCalibrationStatus(
    String externalCalibrationId,
    int situacao,
    String numeroCertificado,
    LocalDate dataCalibracao,
    LocalDate dataEmissaoCertificado,
    String conformidadeExterna,
    String urlPdfExterno
) {
    public boolean hasValidCertificate() {
        return situacao == 99 && numeroCertificado != null && !numeroCertificado.isBlank();
    }
}
