package com.fabrica.scheduling.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(
    name = "parametro_snapshots",
    indexes = {
        @Index(name = "uq_param_snap_chave_filial", columnList = "chave, filial_id", unique = true)
    }
)
public class ParametroSnapshot {

    public static final String GLOBAL_FILIAL = "GLOBAL";

    @Id
    @Column(name = "id", length = 120)
    private String id;

    @Column(name = "chave", nullable = false, length = 100)
    private String chave;

    @Column(name = "filial_id", nullable = false, length = 64)
    private String filialId;

    @Column(name = "valor", nullable = false, length = 255)
    private String valor;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public ParametroSnapshot() {
    }

    public static String buildId(String chave, String filialId) {
        String normalizedFilial = (filialId == null || filialId.isBlank() || "-1".equals(filialId.trim()))
            ? GLOBAL_FILIAL
            : filialId.trim();
        return chave.trim() + ":" + normalizedFilial;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getChave() { return chave; }
    public void setChave(String chave) { this.chave = chave; }

    public String getFilialId() { return filialId; }
    public void setFilialId(String filialId) { this.filialId = filialId; }

    public String getValor() { return valor; }
    public void setValor(String valor) { this.valor = valor; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
