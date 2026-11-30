package com.fabrica.equipment.dto;

import com.fabrica.equipment.domain.Filial;

import java.time.Instant;
import java.util.UUID;

public record FilialResponse(
    UUID id,
    String nome,
    String cnpj,
    String endereco,
    boolean ativo,
    Instant createdAt,
    Instant updatedAt
) {
    public static FilialResponse from(Filial entity) {
        return new FilialResponse(
            entity.getId(),
            entity.getNome(),
            entity.getCnpj(),
            entity.getEndereco(),
            entity.isAtivo(),
            entity.getCreatedAt(),
            entity.getUpdatedAt()
        );
    }
}
