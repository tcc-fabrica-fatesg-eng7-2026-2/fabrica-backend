package com.fabrica.scheduling.dto;

import java.time.Instant;

public record MonitoramentoExecucaoResponse(
    int instrumentosAnalisados,
    int agendamentosCriadosAutomaticos,
    int agendamentosCriadosPendentes,
    int ignoradosJaAbertos,
    Instant executadoEm
) {
}
