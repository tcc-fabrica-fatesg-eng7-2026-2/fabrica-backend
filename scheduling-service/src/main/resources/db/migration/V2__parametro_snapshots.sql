CREATE TABLE IF NOT EXISTS parametro_snapshots (
    id VARCHAR(120) PRIMARY KEY,
    chave VARCHAR(100) NOT NULL,
    filial_id VARCHAR(64) NOT NULL,
    valor VARCHAR(255) NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_param_snap_chave_filial
    ON parametro_snapshots (chave, filial_id);
