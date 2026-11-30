package com.fabrica.scheduling.domain;

public enum StatusAgendamento {
    PENDENTE_APROVACAO,
    SOLICITACAO_ENVIADA,
    AGENDADO_TERCEIRIZADA,
    AGUARDANDO_CERTIFICADO,
    AGUARDANDO_VALIDACAO,
    CONCLUIDO,
    FALHA_INTEGRACAO,
    CANCELADO;

    public boolean isTerminal() {
        return this == CONCLUIDO || this == CANCELADO;
    }

    public boolean isOpen() {
        return !isTerminal();
    }
}
