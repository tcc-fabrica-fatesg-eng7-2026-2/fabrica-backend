package com.fabrica.scheduling.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(
    name = "certificados_calibracao",
    uniqueConstraints = {
        @UniqueConstraint(name = "uk_certificados_agendamento", columnNames = "agendamento_id")
    }
)
public class CertificadoCalibracao {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "filial_id", nullable = false)
    private UUID filialId;

    @Column(name = "agendamento_id", nullable = false)
    private UUID agendamentoId;

    @Column(name = "instrumento_id", nullable = false)
    private UUID instrumentoId;

    @Column(name = "numero_certificado", nullable = false, length = 80)
    private String numeroCertificado;

    @Column(name = "numero_certificado_anterior", length = 80)
    private String numeroCertificadoAnterior;

    @Column(name = "data_calibracao", nullable = false)
    private LocalDate dataCalibracao;

    @Column(name = "data_emissao_certificado")
    private LocalDate dataEmissaoCertificado;

    @Column(name = "conformidade_externa", length = 60)
    private String conformidadeExterna;

    @Column(name = "url_pdf_externo", length = 500)
    private String urlPdfExterno;

    @Column(name = "erro_maximo_encontrado")
    private Double erroMaximoEncontrado;

    @Column(name = "ponto_maior_erro", length = 80)
    private String pontoMaiorErro;

    @Column(name = "erro")
    private Double erro;

    @Column(name = "erro_maximo_aceitavel")
    private Double erroMaximoAceitavel;

    @Column(name = "unidade_medida", length = 30)
    private String unidadeMedida;

    @Column(name = "requer_correcao")
    private Boolean requerCorrecao;

    @Enumerated(EnumType.STRING)
    @Column(name = "status_validacao", nullable = false, length = 30)
    private StatusValidacaoCertificado statusValidacao = StatusValidacaoCertificado.AGUARDANDO_VALIDACAO;

    @Column(name = "validado_por_instrumentador_id")
    private UUID validadoPorInstrumentadorId;

    @Column(name = "validado_por_nome", length = 150)
    private String validadoPorNome;

    @Column(name = "validado_em")
    private Instant validadoEm;

    @Column(name = "observacao", length = 1000)
    private String observacao;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public CertificadoCalibracao() {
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
    public UUID getAgendamentoId() { return agendamentoId; }
    public void setAgendamentoId(UUID agendamentoId) { this.agendamentoId = agendamentoId; }
    public UUID getInstrumentoId() { return instrumentoId; }
    public void setInstrumentoId(UUID instrumentoId) { this.instrumentoId = instrumentoId; }
    public String getNumeroCertificado() { return numeroCertificado; }
    public void setNumeroCertificado(String numeroCertificado) { this.numeroCertificado = numeroCertificado; }
    public String getNumeroCertificadoAnterior() { return numeroCertificadoAnterior; }
    public void setNumeroCertificadoAnterior(String numeroCertificadoAnterior) { this.numeroCertificadoAnterior = numeroCertificadoAnterior; }
    public LocalDate getDataCalibracao() { return dataCalibracao; }
    public void setDataCalibracao(LocalDate dataCalibracao) { this.dataCalibracao = dataCalibracao; }
    public LocalDate getDataEmissaoCertificado() { return dataEmissaoCertificado; }
    public void setDataEmissaoCertificado(LocalDate dataEmissaoCertificado) { this.dataEmissaoCertificado = dataEmissaoCertificado; }
    public String getConformidadeExterna() { return conformidadeExterna; }
    public void setConformidadeExterna(String conformidadeExterna) { this.conformidadeExterna = conformidadeExterna; }
    public String getUrlPdfExterno() { return urlPdfExterno; }
    public void setUrlPdfExterno(String urlPdfExterno) { this.urlPdfExterno = urlPdfExterno; }
    public Double getErroMaximoEncontrado() { return erroMaximoEncontrado; }
    public void setErroMaximoEncontrado(Double erroMaximoEncontrado) { this.erroMaximoEncontrado = erroMaximoEncontrado; }
    public String getPontoMaiorErro() { return pontoMaiorErro; }
    public void setPontoMaiorErro(String pontoMaiorErro) { this.pontoMaiorErro = pontoMaiorErro; }
    public Double getErro() { return erro; }
    public void setErro(Double erro) { this.erro = erro; }
    public Double getErroMaximoAceitavel() { return erroMaximoAceitavel; }
    public void setErroMaximoAceitavel(Double erroMaximoAceitavel) { this.erroMaximoAceitavel = erroMaximoAceitavel; }
    public String getUnidadeMedida() { return unidadeMedida; }
    public void setUnidadeMedida(String unidadeMedida) { this.unidadeMedida = unidadeMedida; }
    public Boolean getRequerCorrecao() { return requerCorrecao; }
    public void setRequerCorrecao(Boolean requerCorrecao) { this.requerCorrecao = requerCorrecao; }
    public StatusValidacaoCertificado getStatusValidacao() { return statusValidacao; }
    public void setStatusValidacao(StatusValidacaoCertificado statusValidacao) { this.statusValidacao = statusValidacao; }
    public UUID getValidadoPorInstrumentadorId() { return validadoPorInstrumentadorId; }
    public void setValidadoPorInstrumentadorId(UUID validadoPorInstrumentadorId) { this.validadoPorInstrumentadorId = validadoPorInstrumentadorId; }
    public String getValidadoPorNome() { return validadoPorNome; }
    public void setValidadoPorNome(String validadoPorNome) { this.validadoPorNome = validadoPorNome; }
    public Instant getValidadoEm() { return validadoEm; }
    public void setValidadoEm(Instant validadoEm) { this.validadoEm = validadoEm; }
    public String getObservacao() { return observacao; }
    public void setObservacao(String observacao) { this.observacao = observacao; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
