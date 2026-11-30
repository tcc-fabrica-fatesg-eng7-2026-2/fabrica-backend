package com.fabrica.scheduling.dto;

import com.fabrica.scheduling.domain.StatusValidacaoCertificado;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ValidarCertificadoRequest(
    @NotNull(message = "Status de validação é obrigatório (APROVADO ou REPROVADO).")
    StatusValidacaoCertificado statusValidacao,

    Double erroMaximoEncontrado,

    @Size(max = 80)
    String pontoMaiorErro,

    Double erro,
    Double erroMaximoAceitavel,

    @Size(max = 30)
    String unidadeMedida,

    Boolean requerCorrecao,

    @Size(max = 1000)
    String observacao,

    Boolean reagendarCorretiva
) {
    public ValidarCertificadoRequest(
        StatusValidacaoCertificado statusValidacao,
        Double erroMaximoEncontrado,
        String pontoMaiorErro,
        Double erro,
        Double erroMaximoAceitavel,
        String unidadeMedida,
        Boolean requerCorrecao,
        String observacao
    ) {
        this(statusValidacao, erroMaximoEncontrado, pontoMaiorErro, erro, erroMaximoAceitavel, unidadeMedida, requerCorrecao, observacao, null);
    }
}
