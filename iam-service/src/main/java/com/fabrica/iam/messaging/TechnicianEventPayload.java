package com.fabrica.iam.messaging;

import com.fabrica.iam.domain.Instrumentador;
import com.fabrica.iam.domain.Role;

import java.time.Instant;
import java.util.UUID;

public record TechnicianEventPayload(
    UUID id,
    String nome,
    String matricula,
    String email,
    String telefone,
    String login,
    Role role,
    String filialId,
    boolean ativo,
    Instant updatedAt
) {
    public static TechnicianEventPayload from(Instrumentador entity) {
        return new TechnicianEventPayload(
            entity.getId(),
            entity.getNome(),
            entity.getMatricula(),
            entity.getEmail(),
            entity.getTelefone(),
            entity.getLogin(),
            entity.getRole(),
            entity.getFilialId(),
            entity.isAtivo(),
            entity.getUpdatedAt()
        );
    }
}
