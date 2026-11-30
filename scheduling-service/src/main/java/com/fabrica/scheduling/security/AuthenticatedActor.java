package com.fabrica.scheduling.security;

import java.util.UUID;

public record AuthenticatedActor(
    String userId,
    String login,
    String role,
    String filialId
) {
    public static final String GLOBAL_FILIAL_ID = "-1";
    public static final String ROLE_ADMIN = "ADMINISTRADOR";

    public boolean isAdmin() {
        return ROLE_ADMIN.equalsIgnoreCase(role);
    }

    public boolean isGlobalAdmin() {
        return isAdmin() && GLOBAL_FILIAL_ID.equals(filialId);
    }

    public boolean canAccessFilial(UUID targetFilialId) {
        if (isGlobalAdmin()) {
            return true;
        }
        return targetFilialId != null && targetFilialId.toString().equals(filialId);
    }

    public UUID parsedUserIdOrNull() {
        if (userId == null || userId.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(userId);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
