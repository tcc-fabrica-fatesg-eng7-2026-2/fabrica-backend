package com.fabrica.integration.support;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class TestJwtFactory {

    private static final String TEST_SECRET = "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970";

    private TestJwtFactory() {
    }

    public static String globalAdmin() {
        return generate(UUID.randomUUID(), "admin", "ADMINISTRADOR", "-1");
    }

    public static String localAdmin(UUID filialId) {
        return generate(UUID.randomUUID(), "admin.local", "ADMINISTRADOR", filialId.toString());
    }

    public static String instrumentador(UUID userId, UUID filialId) {
        return generate(userId, "inst.local", "INSTRUMENTADOR", filialId.toString());
    }

    public static String generate(UUID userId, String login, String role, String filialId) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("tokenType", "ACCESS");
        claims.put("uid", userId.toString());
        claims.put("role", role);
        claims.put("filialId", filialId);
        long now = System.currentTimeMillis();
        return Jwts.builder()
            .setClaims(claims)
            .setSubject(login)
            .setIssuedAt(new Date(now))
            .setExpiration(new Date(now + 3600000L))
            .signWith(Keys.hmacShaKeyFor(TEST_SECRET.getBytes(StandardCharsets.UTF_8)), SignatureAlgorithm.HS256)
            .compact();
    }
}
