package com.fabrica.scheduling.domain;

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
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(
    name = "agendamentos_calibracao",
    indexes = {
        @Index(name = "idx_agendamentos_filial_status", columnList = "filial_id, status"),
        @Index(name = "idx_agendamentos_instrumento_status", columnList = "instrumento_id, status")
    }
)
public class AgendamentoCalibracao {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "filial_id", nullable = false)
    private UUID filialId;

    @Column(name = "instrumento_id", nullable = false)
    private UUID instrumentoId;

    @Column(name = "terceirizada_id")
    private UUID terceirizadaId;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_origem", nullable = false, length = 20)
    private TipoOrigemAgendamento tipoOrigem;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private StatusAgendamento status;

    @Column(name = "data_prevista", nullable = false)
    private LocalDate dataPrevista;

    @Column(name = "aprovado_por_instrumentador_id")
    private UUID aprovadoPorInstrumentadorId;

    @Column(name = "aprovado_em")
    private Instant aprovadoEm;

    @Column(name = "external_calibration_id", length = 80)
    private String externalCalibrationId;

    @Column(name = "external_equipment_id", length = 80)
    private String externalEquipmentId;

    @Column(name = "motivo_falha", length = 500)
    private String motivoFalha;

    @Column(name = "motivo_cancelamento", length = 500)
    private String motivoCancelamento;

    @Column(name = "observacao", length = 1000)
    private String observacao;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public AgendamentoCalibracao() {
    }

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getFilialId() { return filialId; }
    public void setFilialId(UUID filialId) { this.filialId = filialId; }
    public UUID getInstrumentoId() { return instrumentoId; }
    public void setInstrumentoId(UUID instrumentoId) { this.instrumentoId = instrumentoId; }
    public UUID getTerceirizadaId() { return terceirizadaId; }
    public void setTerceirizadaId(UUID terceirizadaId) { this.terceirizadaId = terceirizadaId; }
    public TipoOrigemAgendamento getTipoOrigem() { return tipoOrigem; }
    public void setTipoOrigem(TipoOrigemAgendamento tipoOrigem) { this.tipoOrigem = tipoOrigem; }
    public StatusAgendamento getStatus() { return status; }
    public void setStatus(StatusAgendamento status) { this.status = status; }
    public LocalDate getDataPrevista() { return dataPrevista; }
    public void setDataPrevista(LocalDate dataPrevista) { this.dataPrevista = dataPrevista; }
    public UUID getAprovadoPorInstrumentadorId() { return aprovadoPorInstrumentadorId; }
    public void setAprovadoPorInstrumentadorId(UUID aprovadoPorInstrumentadorId) { this.aprovadoPorInstrumentadorId = aprovadoPorInstrumentadorId; }
    public Instant getAprovadoEm() { return aprovadoEm; }
    public void setAprovadoEm(Instant aprovadoEm) { this.aprovadoEm = aprovadoEm; }
    public String getExternalCalibrationId() { return externalCalibrationId; }
    public void setExternalCalibrationId(String externalCalibrationId) { this.externalCalibrationId = externalCalibrationId; }
    public String getExternalEquipmentId() { return externalEquipmentId; }
    public void setExternalEquipmentId(String externalEquipmentId) { this.externalEquipmentId = externalEquipmentId; }
    public String getMotivoFalha() { return motivoFalha; }
    public void setMotivoFalha(String motivoFalha) { this.motivoFalha = motivoFalha; }
    public String getMotivoCancelamento() { return motivoCancelamento; }
    public void setMotivoCancelamento(String motivoCancelamento) { this.motivoCancelamento = motivoCancelamento; }
    public String getObservacao() { return observacao; }
    public void setObservacao(String observacao) { this.observacao = observacao; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
