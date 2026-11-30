package com.fabrica.scheduling.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(
    name = "instrumento_snapshots",
    indexes = {
        @Index(name = "idx_inst_snap_filial_ativo", columnList = "filial_id, ativo")
    }
)
public class InstrumentoSnapshot {

    @Id
    private UUID id;

    @Column(name = "filial_id", nullable = false)
    private UUID filialId;

    @Column(name = "departamento_id", nullable = false)
    private UUID departamentoId;

    @Column(name = "departamento_nome", length = 120)
    private String departamentoNome;

    @Column(name = "terceirizada_padrao_id")
    private UUID terceirizadaPadraoId;

    @Column(name = "tag", nullable = false, length = 60)
    private String tag;

    @Column(name = "nome", nullable = false, length = 180)
    private String nome;

    @Column(name = "localizacao", length = 180)
    private String localizacao;

    @Column(name = "unidade_medida", length = 30)
    private String unidadeMedida;

    @Column(name = "classificacao", length = 20)
    private String classificacao;

    @Column(name = "equipamento_critico", nullable = false)
    private boolean equipamentoCritico;

    @Column(name = "frequencia", length = 20)
    private String frequencia;

    @Column(name = "periodicidade_dias", nullable = false)
    private Integer periodicidadeDias = 365;

    @Column(name = "agendamento_automatico", nullable = false)
    private boolean agendamentoAutomatico;

    @Column(name = "ativo", nullable = false)
    private boolean ativo = true;

    @Column(name = "data_ultima_calibracao")
    private LocalDate dataUltimaCalibracao;

    @Column(name = "data_proxima_calibracao")
    private LocalDate dataProximaCalibracao;

    @Column(name = "ultimo_numero_certificado", length = 80)
    private String ultimoNumeroCertificado;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public InstrumentoSnapshot() {
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFilialId() { return filialId; }
    public void setFilialId(UUID filialId) { this.filialId = filialId; }

    public UUID getDepartamentoId() { return departamentoId; }
    public void setDepartamentoId(UUID departamentoId) { this.departamentoId = departamentoId; }

    public String getDepartamentoNome() { return departamentoNome; }
    public void setDepartamentoNome(String departamentoNome) { this.departamentoNome = departamentoNome; }

    public UUID getTerceirizadaPadraoId() { return terceirizadaPadraoId; }
    public void setTerceirizadaPadraoId(UUID terceirizadaPadraoId) { this.terceirizadaPadraoId = terceirizadaPadraoId; }

    public String getTag() { return tag; }
    public void setTag(String tag) { this.tag = tag; }

    public String getNome() { return nome; }
    public void setNome(String nome) { this.nome = nome; }

    public String getLocalizacao() { return localizacao; }
    public void setLocalizacao(String localizacao) { this.localizacao = localizacao; }

    public String getUnidadeMedida() { return unidadeMedida; }
    public void setUnidadeMedida(String unidadeMedida) { this.unidadeMedida = unidadeMedida; }

    public String getClassificacao() { return classificacao; }
    public void setClassificacao(String classificacao) { this.classificacao = classificacao; }

    public boolean isEquipamentoCritico() { return equipamentoCritico; }
    public void setEquipamentoCritico(boolean equipamentoCritico) { this.equipamentoCritico = equipamentoCritico; }

    public String getFrequencia() { return frequencia; }
    public void setFrequencia(String frequencia) { this.frequencia = frequencia; }

    public Integer getPeriodicidadeDias() { return periodicidadeDias; }
    public void setPeriodicidadeDias(Integer periodicidadeDias) { this.periodicidadeDias = periodicidadeDias; }

    public boolean isAgendamentoAutomatico() { return agendamentoAutomatico; }
    public void setAgendamentoAutomatico(boolean agendamentoAutomatico) { this.agendamentoAutomatico = agendamentoAutomatico; }

    public boolean isAtivo() { return ativo; }
    public void setAtivo(boolean ativo) { this.ativo = ativo; }

    public LocalDate getDataUltimaCalibracao() { return dataUltimaCalibracao; }
    public void setDataUltimaCalibracao(LocalDate dataUltimaCalibracao) { this.dataUltimaCalibracao = dataUltimaCalibracao; }

    public LocalDate getDataProximaCalibracao() { return dataProximaCalibracao; }
    public void setDataProximaCalibracao(LocalDate dataProximaCalibracao) { this.dataProximaCalibracao = dataProximaCalibracao; }

    public String getUltimoNumeroCertificado() { return ultimoNumeroCertificado; }
    public void setUltimoNumeroCertificado(String ultimoNumeroCertificado) { this.ultimoNumeroCertificado = ultimoNumeroCertificado; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
