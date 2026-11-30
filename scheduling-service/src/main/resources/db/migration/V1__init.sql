-- Flyway V1: Schema inicial do scheduling_db (Spec 003 + Hardening 006: Outbox, ShedLock e índice único parcial)

CREATE TABLE IF NOT EXISTS instrumento_snapshots (
    id UUID PRIMARY KEY,
    filial_id UUID NOT NULL,
    departamento_id UUID NOT NULL,
    departamento_nome VARCHAR(120),
    terceirizada_padrao_id UUID,
    tag VARCHAR(60) NOT NULL,
    nome VARCHAR(180) NOT NULL,
    localizacao VARCHAR(150),
    unidade_medida VARCHAR(30),
    classificacao VARCHAR(30),
    equipamento_critico BOOLEAN NOT NULL DEFAULT FALSE,
    frequencia VARCHAR(30),
    periodicidade_dias INTEGER NOT NULL DEFAULT 365,
    agendamento_automatico BOOLEAN NOT NULL DEFAULT TRUE,
    ativo BOOLEAN NOT NULL DEFAULT TRUE,
    data_ultima_calibracao DATE,
    data_proxima_calibracao DATE,
    ultimo_numero_certificado VARCHAR(80),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_inst_snap_filial_ativo_prox ON instrumento_snapshots (filial_id, ativo, data_proxima_calibracao);

CREATE TABLE IF NOT EXISTS departamento_snapshots (
    id UUID PRIMARY KEY,
    filial_id UUID NOT NULL,
    nome VARCHAR(120) NOT NULL,
    ativo BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE IF NOT EXISTS terceirizada_snapshots (
    id UUID PRIMARY KEY,
    nome VARCHAR(150) NOT NULL,
    cnpj VARCHAR(14),
    codigo_externo VARCHAR(60),
    ativo BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE IF NOT EXISTS instrumentador_snapshots (
    id UUID PRIMARY KEY,
    nome VARCHAR(150) NOT NULL,
    matricula VARCHAR(40),
    email VARCHAR(180),
    login VARCHAR(80) NOT NULL,
    role VARCHAR(30) NOT NULL,
    filial_id VARCHAR(64) NOT NULL,
    ativo BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE IF NOT EXISTS agendamentos_calibracao (
    id UUID PRIMARY KEY,
    filial_id UUID NOT NULL,
    instrumento_id UUID NOT NULL,
    terceirizada_id UUID,
    tipo_origem VARCHAR(20) NOT NULL,
    status VARCHAR(35) NOT NULL,
    data_prevista DATE NOT NULL,
    aprovado_por_instrumentador_id UUID,
    aprovado_em TIMESTAMP WITH TIME ZONE,
    external_calibration_id VARCHAR(80),
    external_equipment_id VARCHAR(80),
    motivo_falha VARCHAR(500),
    motivo_cancelamento VARCHAR(500),
    observacao VARCHAR(500),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_agend_filial_status ON agendamentos_calibracao (filial_id, status);
CREATE INDEX IF NOT EXISTS idx_agend_inst_status ON agendamentos_calibracao (instrumento_id, status);

-- Garante no banco que não existam dois agendamentos abertos simultâneos para o mesmo instrumento em concorrência
CREATE UNIQUE INDEX IF NOT EXISTS uq_agendamento_aberto_instrumento
    ON agendamentos_calibracao (instrumento_id)
    WHERE status NOT IN ('CONCLUIDO', 'CANCELADO');

CREATE TABLE IF NOT EXISTS certificados_calibracao (
    id UUID PRIMARY KEY,
    filial_id UUID NOT NULL,
    agendamento_id UUID NOT NULL UNIQUE,
    instrumento_id UUID NOT NULL,
    numero_certificado VARCHAR(80) NOT NULL,
    numero_certificado_anterior VARCHAR(80),
    data_calibracao DATE NOT NULL,
    data_emissao_certificado DATE,
    conformidade_externa VARCHAR(60),
    url_pdf_externo VARCHAR(500),
    erro_maximo_encontrado DOUBLE PRECISION,
    ponto_maior_erro VARCHAR(80),
    erro DOUBLE PRECISION,
    erro_maximo_aceitavel DOUBLE PRECISION,
    unidade_medida VARCHAR(30),
    requer_correcao BOOLEAN,
    status_validacao VARCHAR(30) NOT NULL,
    validado_por_instrumentador_id UUID,
    validado_por_nome VARCHAR(150),
    validado_em TIMESTAMP WITH TIME ZONE,
    observacao VARCHAR(500),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_cert_filial_inst ON certificados_calibracao (filial_id, instrumento_id);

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
