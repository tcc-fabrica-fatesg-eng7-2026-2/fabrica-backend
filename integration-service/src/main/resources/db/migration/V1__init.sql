-- Flyway V1: Schema inicial do integration_db (Spec 004 + Hardening 006: Outbox e ShedLock)

CREATE TABLE IF NOT EXISTS integracoes_calibracao (
    id UUID PRIMARY KEY,
    agendamento_id UUID NOT NULL UNIQUE,
    filial_id UUID NOT NULL,
    instrumento_id UUID NOT NULL,
    instrumento_tag VARCHAR(60) NOT NULL,
    external_equipment_id VARCHAR(80),
    external_calibration_id VARCHAR(80),
    status VARCHAR(30) NOT NULL,
    tentativas INTEGER NOT NULL DEFAULT 0,
    ultimo_erro VARCHAR(500),
    numero_certificado_coletado VARCHAR(80),
    ultima_consulta_em TIMESTAMP WITH TIME ZONE,
    coletado_em TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_integ_status ON integracoes_calibracao (status);
CREATE INDEX IF NOT EXISTS idx_integ_filial_status ON integracoes_calibracao (filial_id, status);

CREATE TABLE IF NOT EXISTS mapeamentos_equipamento_externo (
    instrumento_id UUID PRIMARY KEY,
    filial_id UUID NOT NULL,
    tag VARCHAR(60) NOT NULL,
    external_equipment_id VARCHAR(80) NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE IF NOT EXISTS logs_integracao (
    id UUID PRIMARY KEY,
    filial_id UUID NOT NULL,
    agendamento_id UUID,
    tipo_operacao VARCHAR(40) NOT NULL,
    sucesso BOOLEAN NOT NULL,
    codigo_status_externo INTEGER,
    mensagem VARCHAR(1000) NOT NULL,
    ocorrido_em TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_logs_integ_filial_ocorrido ON logs_integracao (filial_id, ocorrido_em DESC);

CREATE TABLE IF NOT EXISTS eventos_processados (
    event_id UUID PRIMARY KEY,
    event_type VARCHAR(60) NOT NULL,
    processed_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE IF NOT EXISTS outbox_events (
    id UUID PRIMARY KEY,
    topic VARCHAR(120) NOT NULL,
    message_key VARCHAR(120) NOT NULL,
    event_type VARCHAR(80) NOT NULL,
    payload_json TEXT NOT NULL,
    status VARCHAR(20) NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0,
    last_error VARCHAR(500),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    published_at TIMESTAMP WITH TIME ZONE
);

CREATE INDEX IF NOT EXISTS idx_outbox_status_created ON outbox_events (status, created_at);

CREATE TABLE IF NOT EXISTS shedlock (
    name VARCHAR(64) PRIMARY KEY,
    lock_until TIMESTAMP WITH TIME ZONE NOT NULL,
    locked_at TIMESTAMP WITH TIME ZONE NOT NULL,
    locked_by VARCHAR(255) NOT NULL
);
