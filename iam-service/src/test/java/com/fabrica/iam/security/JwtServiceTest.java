package com.fabrica.iam.security;

import com.fabrica.iam.domain.Instrumentador;
import com.fabrica.iam.domain.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class JwtServiceTest {

    private JwtService jwtService;
    private Instrumentador instrumentador;

    @BeforeEach
    void setUp() {
        jwtService = new JwtService();
        ReflectionTestUtils.setField(jwtService, "secretKey", "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970");
        ReflectionTestUtils.setField(jwtService, "jwtExpiration", 3600000L);
        ReflectionTestUtils.setField(jwtService, "refreshExpiration", 86400000L);

        instrumentador = new Instrumentador();
        instrumentador.setId(UUID.randomUUID());
        instrumentador.setLogin("joao.instrumentador");
        instrumentador.setRole(Role.INSTRUMENTADOR);
        instrumentador.setFilialId("filial-neropolis");
    }

    @Test
    void shouldGenerateAndValidateAccessTokenWithExpectedClaims() {
        String token = jwtService.generateAccessToken(instrumentador);

        assertNotNull(token);
        assertEquals("joao.instrumentador", jwtService.extractLogin(token));
        assertEquals(JwtService.TOKEN_TYPE_ACCESS, jwtService.extractTokenType(token));
        assertEquals("INSTRUMENTADOR", jwtService.extractRole(token));
        assertEquals("filial-neropolis", jwtService.extractFilialId(token));
        assertTrue(jwtService.isAccessTokenValid(token, "joao.instrumentador"));
        assertFalse(jwtService.isRefreshTokenValid(token, "joao.instrumentador"));
    }

    @Test
    void shouldGenerateAndValidateRefreshTokenSeparatelyFromAccessToken() {
        String refreshToken = jwtService.generateRefreshToken(instrumentador);

        assertNotNull(refreshToken);
        assertEquals(JwtService.TOKEN_TYPE_REFRESH, jwtService.extractTokenType(refreshToken));
        assertTrue(jwtService.isRefreshTokenValid(refreshToken, "joao.instrumentador"));
        assertFalse(jwtService.isAccessTokenValid(refreshToken, "joao.instrumentador"));
    }

    @Test
    void shouldRejectExpiredToken() {
        ReflectionTestUtils.setField(jwtService, "jwtExpiration", -1000L);
        String expiredAccess = jwtService.generateAccessToken(instrumentador);

        assertFalse(jwtService.isAccessTokenValid(expiredAccess, "joao.instrumentador"));
    }
}
