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
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
    name = "notificacoes",
    indexes = {
        @Index(name = "idx_notif_filial_status", columnList = "filial_id, status"),
        @Index(name = "idx_notif_evento_origem", columnList = "evento_origem_id")
    }
)
public class Notificacao {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "filial_id", nullable = false)
    private UUID filialId;

    @Column(name = "evento_origem_id")
    private UUID eventoOrigemId;

    @Column(name = "tipo_evento", nullable = false, length = 80)
    private String tipoEvento;

    @Enumerated(EnumType.STRING)
    @Column(name = "canal", nullable = false, length = 20)
    private CanalTipo canal;

    @Column(name = "destinatario", nullable = false, length = 500)
    private String destinatario;

    @Column(name = "assunto", nullable = false, length = 200)
    private String assunto;

    @Column(name = "corpo_resumo", nullable = false, length = 1000)
    private String corpoResumo;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private StatusNotificacao status = StatusNotificacao.PENDENTE;

    @Column(name = "tentativas", nullable = false)
    private int tentativas = 0;

    @Column(name = "ultimo_erro", length = 500)
    private String ultimoErro;

    @Column(name = "enviado_em")
    private Instant enviadoEm;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "canal_config_id")
    private UUID canalConfigId;

    @PrePersist
    void prePersist() {
        if (createdAt == null) createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFilialId() { return filialId; }
    public void setFilialId(UUID filialId) { this.filialId = filialId; }

    public UUID getEventoOrigemId() { return eventoOrigemId; }
    public void setEventoOrigemId(UUID eventoOrigemId) { this.eventoOrigemId = eventoOrigemId; }

    public String getTipoEvento() { return tipoEvento; }
    public void setTipoEvento(String tipoEvento) { this.tipoEvento = tipoEvento; }

    public CanalTipo getCanal() { return canal; }
    public void setCanal(CanalTipo canal) { this.canal = canal; }

    public String getDestinatario() { return destinatario; }
    public void setDestinatario(String destinatario) { this.destinatario = destinatario; }

    public String getAssunto() { return assunto; }
    public void setAssunto(String assunto) { this.assunto = assunto; }

    public String getCorpoResumo() { return corpoResumo; }
    public void setCorpoResumo(String corpoResumo) { this.corpoResumo = corpoResumo; }

    public StatusNotificacao getStatus() { return status; }
    public void setStatus(StatusNotificacao status) { this.status = status; }

    public int getTentativas() { return tentativas; }
    public void setTentativas(int tentativas) { this.tentativas = tentativas; }

    public String getUltimoErro() { return ultimoErro; }
    public void setUltimoErro(String ultimoErro) { this.ultimoErro = ultimoErro; }

    public Instant getEnviadoEm() { return enviadoEm; }
    public void setEnviadoEm(Instant enviadoEm) { this.enviadoEm = enviadoEm; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public UUID getCanalConfigId() { return canalConfigId; }
    public void setCanalConfigId(UUID canalConfigId) { this.canalConfigId = canalConfigId; }
}
