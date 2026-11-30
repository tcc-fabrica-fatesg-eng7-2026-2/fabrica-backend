-- Flyway V1: Schema inicial do iam_db (Spec 001 + Hardening 006)

CREATE TABLE IF NOT EXISTS instrumentadores (
    id UUID PRIMARY KEY,
    nome VARCHAR(150) NOT NULL,
    matricula VARCHAR(40) NOT NULL,
    email VARCHAR(180) NOT NULL,
    telefone VARCHAR(30),
    login VARCHAR(80) NOT NULL,
    senha_hash VARCHAR(255) NOT NULL,
    role VARCHAR(30) NOT NULL,
    filial_id VARCHAR(64) NOT NULL,
    ativo BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_instrumentadores_login UNIQUE (login),
    CONSTRAINT uk_instrumentadores_email UNIQUE (email),
    CONSTRAINT uk_instrumentadores_matricula UNIQUE (matricula)
);

CREATE INDEX IF NOT EXISTS idx_instrumentadores_filial_ativo ON instrumentadores (filial_id, ativo);
