CREATE TABLE IF NOT EXISTS destinatario_snapshots (
    id UUID PRIMARY KEY,
    nome VARCHAR(150) NOT NULL,
    email VARCHAR(180),
    role VARCHAR(30) NOT NULL,
    filial_id VARCHAR(64) NOT NULL,
    ativo BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_dest_snap_filial_ativo ON destinatario_snapshots (filial_id, ativo);

CREATE TABLE IF NOT EXISTS canais_notificacao (
    id UUID PRIMARY KEY,
    filial_id UUID NOT NULL,
    tipo VARCHAR(30) NOT NULL,
    nome VARCHAR(120) NOT NULL,
    destino VARCHAR(500) NOT NULL,
    segredo_header VARCHAR(255),
    eventos_habilitados VARCHAR(300) NOT NULL DEFAULT 'ALL',
    ativo BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_canais_filial_ativo ON canais_notificacao (filial_id, ativo);

CREATE TABLE IF NOT EXISTS notificacoes (
    id UUID PRIMARY KEY,
    filial_id UUID NOT NULL,
    evento_origem_id UUID,
    tipo_evento VARCHAR(80) NOT NULL,
    canal VARCHAR(20) NOT NULL,
    destinatario VARCHAR(500) NOT NULL,
    assunto VARCHAR(200) NOT NULL,
    corpo_resumo VARCHAR(1000) NOT NULL,
    status VARCHAR(20) NOT NULL,
    tentativas INTEGER NOT NULL DEFAULT 0,
    ultimo_erro VARCHAR(500),
    enviado_em TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    canal_config_id UUID
);

CREATE INDEX IF NOT EXISTS idx_notif_filial_status ON notificacoes (filial_id, status);
CREATE INDEX IF NOT EXISTS idx_notif_evento_origem ON notificacoes (evento_origem_id);

CREATE TABLE IF NOT EXISTS eventos_processados (
    event_id UUID PRIMARY KEY,
    event_type VARCHAR(80) NOT NULL,
    processed_at TIMESTAMP WITH TIME ZONE NOT NULL
);
