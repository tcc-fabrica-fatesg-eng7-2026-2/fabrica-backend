package com.fabrica.scheduling.dto;

import com.fabrica.scheduling.domain.SituacaoPrazo;

import java.time.LocalDate;
import java.util.UUID;

public record PainelVencimentoItemResponse(
    UUID instrumentoId,
    UUID filialId,
    UUID departamentoId,
    String departamentoNome,
    UUID terceirizadaPadraoId,
    String terceirizadaPadraoNome,
    String tag,
    String nome,
    String classificacao,
    boolean equipamentoCritico,
    Integer periodicidadeDias,
    boolean agendamentoAutomatico,
    LocalDate dataUltimaCalibracao,
    LocalDate dataProximaCalibracao,
    String ultimoNumeroCertificado,
    Long diasParaVencimento,
    SituacaoPrazo situacaoPrazo,
    boolean possuiAgendamentoAberto
) {
}
