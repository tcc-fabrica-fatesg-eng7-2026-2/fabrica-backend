package com.fabrica.integration.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "mapeamentos_equipamento_externo")
public class MapeamentoEquipamentoExterno {

    @Id
    @Column(name = "instrumento_id", nullable = false)
    private UUID instrumentoId;

    @Column(name = "filial_id", nullable = false)
    private UUID filialId;

    @Column(name = "tag", nullable = false, length = 60)
    private String tag;

    @Column(name = "external_equipment_id", nullable = false, length = 80)
    private String externalEquipmentId;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public MapeamentoEquipamentoExterno() {
    }

    public MapeamentoEquipamentoExterno(UUID instrumentoId, UUID filialId, String tag, String externalEquipmentId) {
        this.instrumentoId = instrumentoId;
        this.filialId = filialId;
        this.tag = tag;
        this.externalEquipmentId = externalEquipmentId;
        this.updatedAt = Instant.now();
    }

    @PrePersist
    @PreUpdate
    public void touch() {
        this.updatedAt = Instant.now();
    }

    public UUID getInstrumentoId() {
        return instrumentoId;
    }

    public void setInstrumentoId(UUID instrumentoId) {
        this.instrumentoId = instrumentoId;
    }

    public UUID getFilialId() {
        return filialId;
    }

    public void setFilialId(UUID filialId) {
        this.filialId = filialId;
    }

    public String getTag() {
        return tag;
    }

    public void setTag(String tag) {
        this.tag = tag;
    }

    public String getExternalEquipmentId() {
        return externalEquipmentId;
    }

    public void setExternalEquipmentId(String externalEquipmentId) {
        this.externalEquipmentId = externalEquipmentId;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
