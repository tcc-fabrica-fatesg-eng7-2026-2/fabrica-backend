package com.fabrica.equipment.dto;

import com.fabrica.equipment.domain.EmpresaTerceirizada;

import java.time.Instant;
import java.util.UUID;

public record TerceirizadaResponse(
    UUID id,
    String nome,
    String cnpj,
    String emailContato,
    String telefoneContato,
    String codigoExterno,
    boolean ativo,
    Instant createdAt,
    Instant updatedAt
) {
    public static TerceirizadaResponse from(EmpresaTerceirizada entity) {
        return new TerceirizadaResponse(
            entity.getId(),
            entity.getNome(),
            entity.getCnpj(),
            entity.getEmailContato(),
            entity.getTelefoneContato(),
            entity.getCodigoExterno(),
            entity.isAtivo(),
            entity.getCreatedAt(),
            entity.getUpdatedAt()
        );
    }
}
