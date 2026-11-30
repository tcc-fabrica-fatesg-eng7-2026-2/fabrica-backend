package com.fabrica.integration.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "integration.metrika")
public class MetrikaProperties {

    private String baseUrl = "http://localhost:8000/api/v1";
    private String username = "667de2b4";
    private String password = "calibre123";
    private int defaultClientId = 1213;
    private int defaultTipoEquipamentoId = 815;
    private int defaultFabricanteId = 74;
    private int classificacaoPadrao = 30;
    private int maxRetries = 3;
    private long retryDelayMs = 500;
    private int connectTimeoutMs = 3000;
    private int readTimeoutMs = 5000;

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public int getDefaultClientId() {
        return defaultClientId;
    }

    public void setDefaultClientId(int defaultClientId) {
        this.defaultClientId = defaultClientId;
    }

    public int getDefaultTipoEquipamentoId() {
        return defaultTipoEquipamentoId;
    }

    public void setDefaultTipoEquipamentoId(int defaultTipoEquipamentoId) {
        this.defaultTipoEquipamentoId = defaultTipoEquipamentoId;
    }

    public int getDefaultFabricanteId() {
        return defaultFabricanteId;
    }

    public void setDefaultFabricanteId(int defaultFabricanteId) {
        this.defaultFabricanteId = defaultFabricanteId;
    }

    public int getClassificacaoPadrao() {
        return classificacaoPadrao;
    }

    public void setClassificacaoPadrao(int classificacaoPadrao) {
        this.classificacaoPadrao = classificacaoPadrao;
    }

    public int getMaxRetries() {
        return maxRetries;
    }

    public void setMaxRetries(int maxRetries) {
        this.maxRetries = maxRetries;
    }

    public long getRetryDelayMs() {
        return retryDelayMs;
    }

    public void setRetryDelayMs(long retryDelayMs) {
        this.retryDelayMs = retryDelayMs;
    }

    public int getConnectTimeoutMs() {
        return connectTimeoutMs;
    }

    public void setConnectTimeoutMs(int connectTimeoutMs) {
        this.connectTimeoutMs = connectTimeoutMs;
    }

    public int getReadTimeoutMs() {
        return readTimeoutMs;
    }

    public void setReadTimeoutMs(int readTimeoutMs) {
        this.readTimeoutMs = readTimeoutMs;
    }
}
