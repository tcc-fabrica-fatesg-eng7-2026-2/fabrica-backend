package com.fabrica.iam.domain;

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
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

@Entity
@Table(
    name = "instrumentadores",
    uniqueConstraints = {
        @UniqueConstraint(name = "uk_instrumentadores_login", columnNames = "login"),
        @UniqueConstraint(name = "uk_instrumentadores_email", columnNames = "email"),
        @UniqueConstraint(name = "uk_instrumentadores_matricula", columnNames = "matricula")
    },
    indexes = {
        @Index(name = "idx_instrumentadores_filial_ativo", columnList = "filial_id, ativo")
    }
)
public class Instrumentador {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "nome", nullable = false, length = 150)
    private String nome;

    @Column(name = "matricula", nullable = false, length = 40)
    private String matricula;

    @Column(name = "email", nullable = false, length = 180)
    private String email;

    @Column(name = "telefone", length = 30)
    private String telefone;

    @Column(name = "login", nullable = false, length = 80)
    private String login;

    @Column(name = "senha_hash", nullable = false, length = 255)
    private String senhaHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 30)
    private Role role;

    @Column(name = "filial_id", nullable = false, length = 64)
    private String filialId;

    @Column(name = "ativo", nullable = false)
    private boolean ativo = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public Instrumentador() {
    }

    @PrePersist
    protected void onCreate() {
        normalizeFields();
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        normalizeFields();
        this.updatedAt = Instant.now();
    }

    private void normalizeFields() {
        if (this.login != null) {
            this.login = this.login.trim().toLowerCase(Locale.ROOT);
        }
        if (this.email != null) {
            this.email = this.email.trim().toLowerCase(Locale.ROOT);
        }
        if (this.matricula != null) {
            this.matricula = this.matricula.trim();
        }
        if (this.nome != null) {
            this.nome = this.nome.trim();
        }
        if (this.telefone != null) {
            String trimmed = this.telefone.trim();
            this.telefone = trimmed.isEmpty() ? null : trimmed;
        }
        if (this.filialId != null) {
            this.filialId = this.filialId.trim();
        }
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public String getNome() { return nome; }
    public void setNome(String nome) { this.nome = nome; }

    public String getMatricula() { return matricula; }
    public void setMatricula(String matricula) { this.matricula = matricula; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getTelefone() { return telefone; }
    public void setTelefone(String telefone) { this.telefone = telefone; }

    public String getLogin() { return login; }
    public void setLogin(String login) { this.login = login; }

    public String getSenhaHash() { return senhaHash; }
    public void setSenhaHash(String senhaHash) { this.senhaHash = senhaHash; }

    public Role getRole() { return role; }
    public void setRole(Role role) { this.role = role; }

    public String getFilialId() { return filialId; }
    public void setFilialId(String filialId) { this.filialId = filialId; }

    public boolean isAtivo() { return ativo; }
    public void setAtivo(boolean ativo) { this.ativo = ativo; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
