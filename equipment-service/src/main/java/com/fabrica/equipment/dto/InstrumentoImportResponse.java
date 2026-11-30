package com.fabrica.equipment.dto;

import java.util.List;

public record InstrumentoImportResponse(
    int totalLidas,
    int criados,
    int atualizados,
    int ignorados,
    List<ImportRowError> erros
) {
    public record ImportRowError(String aba, int linha, String tag, String motivo) {
    }
}
