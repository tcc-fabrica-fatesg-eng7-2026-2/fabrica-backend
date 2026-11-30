package com.fabrica.equipment.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "parametro_metadado")
public class ParametroMetadado {

    @Id
    @Column(name = "id_parametro", length = 80)
    private String chave;

    @Column(name = "descricao", nullable = false, length = 255)
    private String descricao;

    @Column(name = "por_filial", nullable = false)
    private boolean porFilial;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_valor", nullable = false, length = 20)
    private TipoValor tipoValor;

    public ParametroMetadado() {
    }

    public ParametroMetadado(String chave, String descricao, boolean porFilial, TipoValor tipoValor) {
        this.chave = chave;
        this.descricao = descricao;
        this.porFilial = porFilial;
        this.tipoValor = tipoValor;
    }

    public String getChave() { return chave; }
    public void setChave(String chave) { this.chave = chave; }

    public String getDescricao() { return descricao; }
    public void setDescricao(String descricao) { this.descricao = descricao; }

    public boolean isPorFilial() { return porFilial; }
    public void setPorFilial(boolean porFilial) { this.porFilial = porFilial; }

    public TipoValor getTipoValor() { return tipoValor; }
    public void setTipoValor(TipoValor tipoValor) { this.tipoValor = tipoValor; }
}
