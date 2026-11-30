package com.fabrica.notification.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
    name = "destinatario_snapshots",
    indexes = {
        @Index(name = "idx_dest_snap_filial_ativo", columnList = "filial_id, ativo")
    }
)
public class DestinatarioSnapshot {

    @Id
    private UUID id;

    @Column(name = "nome", nullable = false, length = 150)
    private String nome;

    @Column(name = "email", length = 180)
    private String email;

    @Column(name = "role", nullable = false, length = 30)
    private String role;

    @Column(name = "filial_id", nullable = false, length = 64)
    private String filialId;

    @Column(name = "ativo", nullable = false)
    private boolean ativo = true;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public String getNome() { return nome; }
    public void setNome(String nome) { this.nome = nome; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }

    public String getFilialId() { return filialId; }
    public void setFilialId(String filialId) { this.filialId = filialId; }

    public boolean isAtivo() { return ativo; }
    public void setAtivo(boolean ativo) { this.ativo = ativo; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
