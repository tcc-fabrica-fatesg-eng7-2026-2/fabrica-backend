package com.fabrica.equipment.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

@Entity
@Table(
    name = "empresas_terceirizadas",
    uniqueConstraints = {
        @UniqueConstraint(name = "uk_terceirizadas_cnpj", columnNames = "cnpj")
    }
)
public class EmpresaTerceirizada {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "nome", nullable = false, length = 180)
    private String nome;

    @Column(name = "cnpj", nullable = false, length = 14)
    private String cnpj;

    @Column(name = "email_contato", length = 180)
    private String emailContato;

    @Column(name = "telefone_contato", length = 30)
    private String telefoneContato;

    @Column(name = "codigo_externo", length = 64)
    private String codigoExterno;

    @Column(name = "ativo", nullable = false)
    private boolean ativo = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public EmpresaTerceirizada() {
    }

    @PrePersist
    protected void onCreate() {
        normalize();
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        normalize();
        this.updatedAt = Instant.now();
    }

    private void normalize() {
        if (this.nome != null) {
            this.nome = this.nome.trim();
        }
        if (this.cnpj != null) {
            this.cnpj = this.cnpj.replaceAll("\\D", "");
        }
        if (this.emailContato != null) {
            String trimmed = this.emailContato.trim().toLowerCase(Locale.ROOT);
            this.emailContato = trimmed.isEmpty() ? null : trimmed;
        }
        if (this.telefoneContato != null) {
            String trimmed = this.telefoneContato.trim();
            this.telefoneContato = trimmed.isEmpty() ? null : trimmed;
        }
        if (this.codigoExterno != null) {
            String trimmed = this.codigoExterno.trim();
            this.codigoExterno = trimmed.isEmpty() ? null : trimmed;
        }
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public String getNome() { return nome; }
    public void setNome(String nome) { this.nome = nome; }

    public String getCnpj() { return cnpj; }
    public void setCnpj(String cnpj) { this.cnpj = cnpj; }

    public String getEmailContato() { return emailContato; }
    public void setEmailContato(String emailContato) { this.emailContato = emailContato; }

    public String getTelefoneContato() { return telefoneContato; }
    public void setTelefoneContato(String telefoneContato) { this.telefoneContato = telefoneContato; }

    public String getCodigoExterno() { return codigoExterno; }
    public void setCodigoExterno(String codigoExterno) { this.codigoExterno = codigoExterno; }

    public boolean isAtivo() { return ativo; }
    public void setAtivo(boolean ativo) { this.ativo = ativo; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
