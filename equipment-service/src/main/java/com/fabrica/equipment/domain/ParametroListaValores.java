package com.fabrica.equipment.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "parametro_lista_valores")
public class ParametroListaValores {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "id_parametro", nullable = false)
    private ParametroMetadado parametro;

    @Column(name = "valor_permitido", nullable = false, length = 100)
    private String valorPermitido;

    public ParametroListaValores() {
    }

    public ParametroListaValores(ParametroMetadado parametro, String valorPermitido) {
        this.parametro = parametro;
        this.valorPermitido = valorPermitido;
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public ParametroMetadado getParametro() { return parametro; }
    public void setParametro(ParametroMetadado parametro) { this.parametro = parametro; }

    public String getValorPermitido() { return valorPermitido; }
    public void setValorPermitido(String valorPermitido) { this.valorPermitido = valorPermitido; }
}
