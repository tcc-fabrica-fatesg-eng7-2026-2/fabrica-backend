package com.fabrica.integration.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
    name = "integracoes_calibracao",
    indexes = {
        @Index(name = "idx_integ_status", columnList = "status"),
        @Index(name = "idx_integ_filial_status", columnList = "filial_id, status")
    }
)
public class IntegracaoCalibracao {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "agendamento_id", nullable = false, unique = true)
    private UUID agendamentoId;

    @Column(name = "filial_id", nullable = false)
    private UUID filialId;

    @Column(name = "instrumento_id", nullable = false)
    private UUID instrumentoId;

    @Column(name = "instrumento_tag", nullable = false, length = 60)
    private String instrumentoTag;

    @Column(name = "external_equipment_id", length = 80)
    private String externalEquipmentId;

    @Column(name = "external_calibration_id", length = 80)
    private String externalCalibrationId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private StatusIntegracao status = StatusIntegracao.PENDENTE;

    @Column(name = "tentativas", nullable = false)
    private int tentativas = 0;

    @Column(name = "ultimo_erro", length = 500)
    private String ultimoErro;

    @Column(name = "numero_certificado_coletado", length = 80)
    private String numeroCertificadoColetado;

    @Column(name = "ultima_consulta_em")
    private Instant ultimaConsultaEm;

    @Column(name = "coletado_em")
    private Instant coletadoEm;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    public void onCreate() {
        Instant now = Instant.now();
        if (this.createdAt == null) {
            this.createdAt = now;
        }
        this.updatedAt = now;
    }

    @PreUpdate
    public void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public UUID getAgendamentoId() {
        return agendamentoId;
    }

    public void setAgendamentoId(UUID agendamentoId) {
        this.agendamentoId = agendamentoId;
    }

    public UUID getFilialId() {
        return filialId;
    }

    public void setFilialId(UUID filialId) {
        this.filialId = filialId;
    }

    public UUID getInstrumentoId() {
        return instrumentoId;
    }

    public void setInstrumentoId(UUID instrumentoId) {
        this.instrumentoId = instrumentoId;
    }

    public String getInstrumentoTag() {
        return instrumentoTag;
    }

    public void setInstrumentoTag(String instrumentoTag) {
        this.instrumentoTag = instrumentoTag;
    }

    public String getExternalEquipmentId() {
        return externalEquipmentId;
    }

    public void setExternalEquipmentId(String externalEquipmentId) {
        this.externalEquipmentId = externalEquipmentId;
    }

    public String getExternalCalibrationId() {
        return externalCalibrationId;
    }

    public void setExternalCalibrationId(String externalCalibrationId) {
        this.externalCalibrationId = externalCalibrationId;
    }

    public StatusIntegracao getStatus() {
        return status;
    }

    public void setStatus(StatusIntegracao status) {
        this.status = status;
    }

    public int getTentativas() {
        return tentativas;
    }

    public void setTentativas(int tentativas) {
        this.tentativas = tentativas;
    }

    public String getUltimoErro() {
        return ultimoErro;
    }

    public void setUltimoErro(String ultimoErro) {
        this.ultimoErro = ultimoErro;
    }

    public String getNumeroCertificadoColetado() {
        return numeroCertificadoColetado;
    }

    public void setNumeroCertificadoColetado(String numeroCertificadoColetado) {
        this.numeroCertificadoColetado = numeroCertificadoColetado;
    }

    public Instant getUltimaConsultaEm() {
        return ultimaConsultaEm;
    }

    public void setUltimaConsultaEm(Instant ultimaConsultaEm) {
        this.ultimaConsultaEm = ultimaConsultaEm;
    }

    public Instant getColetadoEm() {
        return coletadoEm;
    }

    public void setColetadoEm(Instant coletadoEm) {
        this.coletadoEm = coletadoEm;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
