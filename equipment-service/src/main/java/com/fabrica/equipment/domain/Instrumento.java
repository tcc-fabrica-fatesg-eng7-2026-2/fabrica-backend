package com.fabrica.equipment.domain;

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
    name = "instrumentos",
    uniqueConstraints = {
        @UniqueConstraint(name = "uk_instrumentos_filial_tag", columnNames = {"filial_id", "tag"})
    },
    indexes = {
        @Index(name = "idx_instrumentos_filial_depto", columnList = "filial_id, departamento_id, ativo"),
        @Index(name = "idx_instrumentos_terceirizada", columnList = "terceirizada_padrao_id, ativo")
    }
)
public class Instrumento {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "filial_id", nullable = false)
    private UUID filialId;

    @Column(name = "departamento_id", nullable = false)
    private UUID departamentoId;

    @Column(name = "terceirizada_padrao_id")
    private UUID terceirizadaPadraoId;

    @Column(name = "tag", nullable = false, length = 60)
    private String tag;

    @Column(name = "tag_anterior", length = 60)
    private String tagAnterior;

    @Column(name = "cor_etiqueta", length = 30)
    private String corEtiqueta;

    @Column(name = "nome", nullable = false, length = 180)
    private String nome;

    @Column(name = "localizacao", nullable = false, length = 180)
    private String localizacao;

    @Column(name = "equipamento_associado", length = 180)
    private String equipamentoAssociado;

    @Column(name = "descricao", length = 1000)
    private String descricao;

    @Column(name = "range_inicial")
    private Double rangeInicial;

    @Column(name = "range_final")
    private Double rangeFinal;

    @Column(name = "faixa_uso_inicial")
    private Double faixaUsoInicial;

    @Column(name = "faixa_uso_final")
    private Double faixaUsoFinal;

    @Column(name = "unidade_medida", nullable = false, length = 30)
    private String unidadeMedida;

    @Enumerated(EnumType.STRING)
    @Column(name = "classificacao", nullable = false, length = 20)
    private ClassificacaoInstrumento classificacao;

    @Column(name = "equipamento_critico", nullable = false)
    private boolean equipamentoCritico;

    @Enumerated(EnumType.STRING)
    @Column(name = "frequencia", nullable = false, length = 20)
    private FrequenciaCalibracao frequencia;

    @Column(name = "periodicidade_dias", nullable = false)
    private Integer periodicidadeDias;

    @Column(name = "numero_sap", length = 60)
    private String numeroSap;

    @Column(name = "numero_plano", length = 60)
    private String numeroPlano;

    @Column(name = "agendamento_automatico", nullable = false)
    private boolean agendamentoAutomatico;

    @Column(name = "ativo", nullable = false)
    private boolean ativo = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public Instrumento() {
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
        if (this.tag != null) {
            this.tag = this.tag.trim().toUpperCase(Locale.ROOT);
        }
        if (this.tagAnterior != null) {
            String t = this.tagAnterior.trim();
            this.tagAnterior = t.isEmpty() ? null : t.toUpperCase(Locale.ROOT);
        }
        if (this.corEtiqueta != null) {
            String t = this.corEtiqueta.trim();
            this.corEtiqueta = t.isEmpty() ? null : t.toUpperCase(Locale.ROOT);
        }
        if (this.nome != null) {
            this.nome = this.nome.trim();
        }
        if (this.localizacao != null) {
            this.localizacao = this.localizacao.trim();
        }
        if (this.unidadeMedida != null) {
            this.unidadeMedida = this.unidadeMedida.trim();
        }
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getFilialId() { return filialId; }
    public void setFilialId(UUID filialId) { this.filialId = filialId; }

    public UUID getDepartamentoId() { return departamentoId; }
    public void setDepartamentoId(UUID departamentoId) { this.departamentoId = departamentoId; }

    public UUID getTerceirizadaPadraoId() { return terceirizadaPadraoId; }
    public void setTerceirizadaPadraoId(UUID terceirizadaPadraoId) { this.terceirizadaPadraoId = terceirizadaPadraoId; }

    public String getTag() { return tag; }
    public void setTag(String tag) { this.tag = tag; }

    public String getTagAnterior() { return tagAnterior; }
    public void setTagAnterior(String tagAnterior) { this.tagAnterior = tagAnterior; }

    public String getCorEtiqueta() { return corEtiqueta; }
    public void setCorEtiqueta(String corEtiqueta) { this.corEtiqueta = corEtiqueta; }

    public String getNome() { return nome; }
    public void setNome(String nome) { this.nome = nome; }

    public String getLocalizacao() { return localizacao; }
    public void setLocalizacao(String localizacao) { this.localizacao = localizacao; }

    public String getEquipamentoAssociado() { return equipamentoAssociado; }
    public void setEquipamentoAssociado(String equipamentoAssociado) { this.equipamentoAssociado = equipamentoAssociado; }

    public String getDescricao() { return descricao; }
    public void setDescricao(String descricao) { this.descricao = descricao; }

    public Double getRangeInicial() { return rangeInicial; }
    public void setRangeInicial(Double rangeInicial) { this.rangeInicial = rangeInicial; }

    public Double getRangeFinal() { return rangeFinal; }
    public void setRangeFinal(Double rangeFinal) { this.rangeFinal = rangeFinal; }

    public Double getFaixaUsoInicial() { return faixaUsoInicial; }
    public void setFaixaUsoInicial(Double faixaUsoInicial) { this.faixaUsoInicial = faixaUsoInicial; }

    public Double getFaixaUsoFinal() { return faixaUsoFinal; }
    public void setFaixaUsoFinal(Double faixaUsoFinal) { this.faixaUsoFinal = faixaUsoFinal; }

    public String getUnidadeMedida() { return unidadeMedida; }
    public void setUnidadeMedida(String unidadeMedida) { this.unidadeMedida = unidadeMedida; }

    public ClassificacaoInstrumento getClassificacao() { return classificacao; }
    public void setClassificacao(ClassificacaoInstrumento classificacao) { this.classificacao = classificacao; }

    public boolean isEquipamentoCritico() { return equipamentoCritico; }
    public void setEquipamentoCritico(boolean equipamentoCritico) { this.equipamentoCritico = equipamentoCritico; }

    public FrequenciaCalibracao getFrequencia() { return frequencia; }
    public void setFrequencia(FrequenciaCalibracao frequencia) { this.frequencia = frequencia; }

    public Integer getPeriodicidadeDias() { return periodicidadeDias; }
    public void setPeriodicidadeDias(Integer periodicidadeDias) { this.periodicidadeDias = periodicidadeDias; }

    public String getNumeroSap() { return numeroSap; }
    public void setNumeroSap(String numeroSap) { this.numeroSap = numeroSap; }

    public String getNumeroPlano() { return numeroPlano; }
    public void setNumeroPlano(String numeroPlano) { this.numeroPlano = numeroPlano; }

    public boolean isAgendamentoAutomatico() { return agendamentoAutomatico; }
    public void setAgendamentoAutomatico(boolean agendamentoAutomatico) { this.agendamentoAutomatico = agendamentoAutomatico; }

    public boolean isAtivo() { return ativo; }
    public void setAtivo(boolean ativo) { this.ativo = ativo; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
