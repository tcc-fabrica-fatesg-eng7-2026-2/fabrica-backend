package com.fabrica.integration.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.util.Date;
import java.util.Optional;

@Component
public class JwtTokenValidator {

    private static final String TOKEN_TYPE_ACCESS = "ACCESS";

    @Value("${jwt.secret}")
    private String secretKey;

    public Optional<AuthenticatedActor> parseAccessToken(String token) {
        try {
            Claims claims = Jwts.parserBuilder()
                .setSigningKey(getSignInKey())
                .build()
                .parseClaimsJws(token)
                .getBody();

            Date expiration = claims.getExpiration();
            String tokenType = claims.get("tokenType", String.class);
            String login = claims.getSubject();
            String role = claims.get("role", String.class);
            String filialId = claims.get("filialId", String.class);
            String uid = claims.get("uid", String.class);

            if (expiration == null || !expiration.after(new Date())) {
                return Optional.empty();
            }
            if (!TOKEN_TYPE_ACCESS.equals(tokenType) || login == null || role == null || filialId == null) {
                return Optional.empty();
            }
            return Optional.of(new AuthenticatedActor(uid, login, role, filialId));
        } catch (Exception ex) {
            return Optional.empty();
        }
    }

    private Key getSignInKey() {
        return Keys.hmacShaKeyFor(secretKey.getBytes(StandardCharsets.UTF_8));
    }
}
