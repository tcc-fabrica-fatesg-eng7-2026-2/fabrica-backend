package com.fabrica.equipment.dto;

import com.fabrica.equipment.domain.Departamento;

import java.time.Instant;
import java.util.UUID;

public record DepartamentoResponse(
    UUID id,
    UUID filialId,
    String nome,
    String codigo,
    String descricao,
    boolean ativo,
    Instant createdAt,
    Instant updatedAt
) {
    public static DepartamentoResponse from(Departamento entity) {
        return new DepartamentoResponse(
            entity.getId(),
            entity.getFilialId(),
            entity.getNome(),
            entity.getCodigo(),
            entity.getDescricao(),
            entity.isAtivo(),
            entity.getCreatedAt(),
            entity.getUpdatedAt()
        );
    }
}
