package com.fabrica.integration.dto;

import java.time.Instant;

public record SincronizacaoResumoResponse(
    int consultadas,
    int certificadosColetados,
    int aindaPendentes,
    int erros,
    Instant executadoEm
) {
}
