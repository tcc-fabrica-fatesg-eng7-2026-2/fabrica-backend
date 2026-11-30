package com.fabrica.iam.dto;

import com.fabrica.iam.domain.Instrumentador;
import com.fabrica.iam.domain.Role;

import java.time.Instant;
import java.util.UUID;

public record InstrumentadorResponse(
    UUID id,
    String nome,
    String matricula,
    String email,
    String telefone,
    String login,
    Role role,
    String filialId,
    boolean ativo,
    Instant createdAt,
    Instant updatedAt
) {
    public static InstrumentadorResponse from(Instrumentador entity) {
        return new InstrumentadorResponse(
            entity.getId(),
            entity.getNome(),
            entity.getMatricula(),
            entity.getEmail(),
            entity.getTelefone(),
            entity.getLogin(),
            entity.getRole(),
            entity.getFilialId(),
            entity.isAtivo(),
            entity.getCreatedAt(),
            entity.getUpdatedAt()
        );
    }
}
