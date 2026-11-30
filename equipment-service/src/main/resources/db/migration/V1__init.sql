-- Flyway V1: Schema inicial do equipment_db (Spec 002 + Hardening 006)

CREATE TABLE IF NOT EXISTS filiais (
    id UUID PRIMARY KEY,
    nome VARCHAR(150) NOT NULL,
    cnpj VARCHAR(14) NOT NULL,
    codigo VARCHAR(40),
    cidade VARCHAR(100),
    uf VARCHAR(2),
    ativo BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_filiais_cnpj UNIQUE (cnpj)
);

CREATE TABLE IF NOT EXISTS departamentos (
    id UUID PRIMARY KEY,
    filial_id UUID NOT NULL,
    nome VARCHAR(120) NOT NULL,
    descricao VARCHAR(255),
    ativo BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_departamentos_filial_nome UNIQUE (filial_id, nome)
);

CREATE INDEX IF NOT EXISTS idx_departamentos_filial_ativo ON departamentos (filial_id, ativo);

CREATE TABLE IF NOT EXISTS empresas_terceirizadas (
    id UUID PRIMARY KEY,
    nome VARCHAR(150) NOT NULL,
    cnpj VARCHAR(14) NOT NULL,
    codigo_externo VARCHAR(60),
    email VARCHAR(180),
    telefone VARCHAR(30),
    contato_principal VARCHAR(120),
    ativo BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_terceirizadas_cnpj UNIQUE (cnpj)
);

CREATE TABLE IF NOT EXISTS instrumentos (
    id UUID PRIMARY KEY,
    filial_id UUID NOT NULL,
    departamento_id UUID NOT NULL,
    terceirizada_padrao_id UUID,
    tag VARCHAR(60) NOT NULL,
    tag_anterior VARCHAR(60),
    cor_etiqueta VARCHAR(30),
    nome VARCHAR(180) NOT NULL,
    localizacao VARCHAR(150),
    equipamento_associado VARCHAR(150),
    descricao VARCHAR(500),
    range_inicial DOUBLE PRECISION,
    range_final DOUBLE PRECISION,
    faixa_uso_inicial DOUBLE PRECISION,
    faixa_uso_final DOUBLE PRECISION,
    unidade_medida VARCHAR(30),
    classificacao VARCHAR(30) NOT NULL,
    equipamento_critico BOOLEAN NOT NULL,
    frequencia VARCHAR(30) NOT NULL,
    periodicidade_dias INTEGER NOT NULL,
    numero_sap VARCHAR(60),
    numero_plano VARCHAR(60),
    agendamento_automatico BOOLEAN NOT NULL DEFAULT TRUE,
    ativo BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_instrumentos_filial_tag UNIQUE (filial_id, tag)
);

CREATE INDEX IF NOT EXISTS idx_instrumentos_filial_ativo ON instrumentos (filial_id, ativo);
CREATE INDEX IF NOT EXISTS idx_instrumentos_depto ON instrumentos (departamento_id);

CREATE TABLE IF NOT EXISTS parametro_metadado (
    chave VARCHAR(80) PRIMARY KEY,
    descricao VARCHAR(255) NOT NULL,
    tipo VARCHAR(30) NOT NULL,
    valor_padrao VARCHAR(255)
);

CREATE TABLE IF NOT EXISTS parametro_valor (
    id UUID PRIMARY KEY,
    chave VARCHAR(80) NOT NULL,
    filial_id VARCHAR(64) NOT NULL,
    valor VARCHAR(255) NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_parametro_valor_chave_filial UNIQUE (chave, filial_id)
);

CREATE TABLE IF NOT EXISTS parametro_lista_valores (
    id UUID PRIMARY KEY,
    chave VARCHAR(80) NOT NULL,
    valor VARCHAR(120) NOT NULL,
    ordem INTEGER NOT NULL DEFAULT 0
);
