CREATE INDEX IF NOT EXISTS idx_int_cal_agendamento_status
    ON integracoes_calibracao (agendamento_id, status);
