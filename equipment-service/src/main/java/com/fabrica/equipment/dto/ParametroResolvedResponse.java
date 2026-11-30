package com.fabrica.equipment.dto;

import com.fabrica.equipment.domain.TipoValor;

import java.util.List;

public record ParametroResolvedResponse(
    String chave,
    String descricao,
    TipoValor tipoValor,
    boolean porFilial,
    String filialIdEfetiva,
    String valor,
    List<String> valoresPermitidos
) {
}
