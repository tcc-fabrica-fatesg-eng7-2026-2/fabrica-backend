package com.fabrica.equipment.domain;

public enum FrequenciaCalibracao {
    SEMESTRAL(180),
    ANUAL(365),
    PERSONALIZADA(null);

    private final Integer defaultDays;

    FrequenciaCalibracao(Integer defaultDays) {
        this.defaultDays = defaultDays;
    }

    public Integer getDefaultDays() {
        return defaultDays;
    }
}
