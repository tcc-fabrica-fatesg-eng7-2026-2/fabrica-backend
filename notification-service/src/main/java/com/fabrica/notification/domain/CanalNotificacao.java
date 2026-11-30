package com.fabrica.notification.domain;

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
    name = "canais_notificacao",
    indexes = {
        @Index(name = "idx_canais_filial_ativo", columnList = "filial_id, ativo")
    }
)
public class CanalNotificacao {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "filial_id", nullable = false)
    private UUID filialId;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo", nullable = false, length = 30)
    private TipoCanalConfig tipo;

    @Column(name = "nome", nullable = false, length = 120)
    private String nome;

    @Column(name = "destino", nullable = false, length = 500)
    private String destino;

    @Column(name = "segredo_header", length = 255)
    private String segredoHeader;

    @Column(name = "eventos_habilitados", nullable = false, length = 300)
    private String eventosHabilitados = "ALL";

    @Column(name = "ativo", nullable = false)
    private boolean ativo = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    void prePersist() {
        Instant now = Instant.now();
        if (createdAt == null) createdAt = now;
        if (updatedAt == null) updatedAt = now;
        if (eventosHabilitados == null || eventosHabilitados.isBlank()) eventosHabilitados = "ALL";
    }

    @PreUpdate
    void preUpdate() {
        updatedAt = Instant.now();
    }

    public boolean supportsEvent(String eventType) {
        if (!ativo || eventosHabilitados == null || eventosHabilitados.isBlank()) {
            return false;
        }
        String trimmed = eventosHabilitados.trim();
        if ("ALL".equalsIgnoreCase(trimmed)) {
            return true;
        }
        for (String part : trimmed.split(",")) {
            if (part.trim().equalsIgnoreCase(eventType)) {
                return true;
            }
        }
        return false;
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFilialId() { return filialId; }
    public void setFilialId(UUID filialId) { this.filialId = filialId; }

    public TipoCanalConfig getTipo() { return tipo; }
    public void setTipo(TipoCanalConfig tipo) { this.tipo = tipo; }

    public String getNome() { return nome; }
    public void setNome(String nome) { this.nome = nome; }

    public String getDestino() { return destino; }
    public void setDestino(String destino) { this.destino = destino; }

    public String getSegredoHeader() { return segredoHeader; }
    public void setSegredoHeader(String segredoHeader) { this.segredoHeader = segredoHeader; }

    public String getEventosHabilitados() { return eventosHabilitados; }
    public void setEventosHabilitados(String eventosHabilitados) { this.eventosHabilitados = eventosHabilitados; }

    public boolean isAtivo() { return ativo; }
    public void setAtivo(boolean ativo) { this.ativo = ativo; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
