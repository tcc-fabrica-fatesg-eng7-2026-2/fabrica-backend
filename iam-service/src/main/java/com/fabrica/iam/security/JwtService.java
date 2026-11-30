package com.fabrica.iam.security;

import com.fabrica.iam.domain.Instrumentador;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

@Service
public class JwtService {

    public static final String TOKEN_TYPE_ACCESS = "ACCESS";
    public static final String TOKEN_TYPE_REFRESH = "REFRESH";

    @Value("${jwt.secret}")
    private String secretKey;

    @Value("${jwt.expiration}")
    private long jwtExpiration;

    @Value("${jwt.refresh-expiration:86400000}")
    private long refreshExpiration;

    public String generateAccessToken(Instrumentador instrumentador) {
        Map<String, Object> extraClaims = new HashMap<>();
        extraClaims.put("tokenType", TOKEN_TYPE_ACCESS);
        if (instrumentador.getId() != null) {
            extraClaims.put("uid", instrumentador.getId().toString());
        }
        extraClaims.put("role", instrumentador.getRole().name());
        extraClaims.put("filialId", instrumentador.getFilialId());
        return buildToken(extraClaims, instrumentador.getLogin(), jwtExpiration);
    }

    public String generateRefreshToken(Instrumentador instrumentador) {
        Map<String, Object> extraClaims = new HashMap<>();
        extraClaims.put("tokenType", TOKEN_TYPE_REFRESH);
        if (instrumentador.getId() != null) {
            extraClaims.put("uid", instrumentador.getId().toString());
        }
        return buildToken(extraClaims, instrumentador.getLogin(), refreshExpiration);
    }

    public long getExpirationSeconds() {
        return jwtExpiration / 1000L;
    }

    private String buildToken(Map<String, Object> extraClaims, String subject, long expiration) {
        long now = System.currentTimeMillis();
        return Jwts.builder()
            .setClaims(extraClaims)
            .setSubject(subject)
            .setIssuedAt(new Date(now))
            .setExpiration(new Date(now + expiration))
            .signWith(getSignInKey(), SignatureAlgorithm.HS256)
            .compact();
    }

    public String extractLogin(String token) {
        return extractClaim(token, Claims::getSubject);
    }

    public String extractTokenType(String token) {
        return extractClaim(token, claims -> claims.get("tokenType", String.class));
    }

    public String extractRole(String token) {
        return extractClaim(token, claims -> claims.get("role", String.class));
    }

    public String extractFilialId(String token) {
        return extractClaim(token, claims -> claims.get("filialId", String.class));
    }

    public <T> T extractClaim(String token, Function<Claims, T> claimsResolver) {
        final Claims claims = extractAllClaims(token);
        return claimsResolver.apply(claims);
    }

    public boolean isAccessTokenValid(String token, String login) {
        return isTokenValidForType(token, login, TOKEN_TYPE_ACCESS);
    }

    public boolean isRefreshTokenValid(String token, String login) {
        return isTokenValidForType(token, login, TOKEN_TYPE_REFRESH);
    }

    private boolean isTokenValidForType(String token, String login, String expectedType) {
        try {
            Claims claims = extractAllClaims(token);
            String subject = claims.getSubject();
            String tokenType = claims.get("tokenType", String.class);
            Date expiration = claims.getExpiration();
            return subject != null
                && subject.equalsIgnoreCase(login)
                && expectedType.equals(tokenType)
                && expiration != null
                && expiration.after(new Date());
        } catch (Exception ex) {
            return false;
        }
    }

    private Claims extractAllClaims(String token) {
        return Jwts.parserBuilder()
            .setSigningKey(getSignInKey())
            .build()
            .parseClaimsJws(token)
            .getBody();
    }

    private Key getSignInKey() {
        byte[] keyBytes = secretKey.getBytes(StandardCharsets.UTF_8);
        return Keys.hmacShaKeyFor(keyBytes);
    }
}
