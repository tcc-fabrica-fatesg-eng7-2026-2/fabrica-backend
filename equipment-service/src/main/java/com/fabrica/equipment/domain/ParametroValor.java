package com.fabrica.equipment.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.util.UUID;

@Entity
@Table(
    name = "parametro_valor",
    uniqueConstraints = {
        @UniqueConstraint(name = "uk_parametro_valor_chave_filial", columnNames = {"id_parametro", "filial_id"})
    }
)
public class ParametroValor {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "id_parametro", nullable = false)
    private ParametroMetadado parametro;

    @Column(name = "filial_id", nullable = false, length = 64)
    private String filialId;

    @Column(name = "valor", nullable = false, length = 255)
    private String valor;

    public ParametroValor() {
    }

    public ParametroValor(ParametroMetadado parametro, String filialId, String valor) {
        this.parametro = parametro;
        this.filialId = filialId;
        this.valor = valor;
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public ParametroMetadado getParametro() { return parametro; }
    public void setParametro(ParametroMetadado parametro) { this.parametro = parametro; }

    public String getFilialId() { return filialId; }
    public void setFilialId(String filialId) { this.filialId = filialId; }

    public String getValor() { return valor; }
    public void setValor(String valor) { this.valor = valor; }
}
