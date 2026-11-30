package com.fabrica.iam.security;

import com.fabrica.iam.domain.Role;

import java.util.UUID;

public record AuthenticatedActor(
    UUID id,
    String login,
    Role role,
    String filialId
) {
    public static final String GLOBAL_FILIAL_ID = "-1";

    public boolean isAdmin() {
        return role == Role.ADMINISTRADOR;
    }

    public boolean isGlobalAdmin() {
        return isAdmin() && GLOBAL_FILIAL_ID.equals(filialId);
    }
}
