package com.fabrica.platform;

import com.fabrica.platform.dto.PageResponse;
import com.fabrica.platform.exception.ProblemDetailFactory;
import com.fabrica.platform.observability.SensitiveDataMaskingConverter;
import com.fabrica.platform.security.AuthenticatedActor;
import com.fabrica.platform.security.JwtTokenValidator;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PlatformCommonTest {

    private static final String SECRET = "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970";

    @Test
    void pageResponseProducesUnifiedDataMetaEnvelope() {
        PageResponse<String> page = PageResponse.from(new PageImpl<>(List.of("a", "b"), PageRequest.of(1, 2), 5));
        assertThat(page.data()).containsExactly("a", "b");
        assertThat(page.meta().page()).isEqualTo(1);
        assertThat(page.meta().size()).isEqualTo(2);
        assertThat(page.meta().totalElements()).isEqualTo(5);
        assertThat(page.meta().totalPages()).isEqualTo(3);
    }

    @Test
    void problemDetailFactoryBuildsRfc7807InternalServerError() {
        ResponseEntity<ProblemDetail> resp = ProblemDetailFactory.internalServerError("/api/v1/test");
        assertThat(resp.getStatusCode().value()).isEqualTo(500);
        assertThat(resp.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(resp.getBody()).isNotNull();
        assertThat(resp.getBody().getType().toString()).isEqualTo("https://fabrica.local/problems/internal-error");
    }

    @Test
    void sensitiveDataMaskingConverterRedactsSecrets() {
        String masked = SensitiveDataMaskingConverter.mask("Authorization: Bearer abc.def.ghi password=segredo secret=xyz");
        assertThat(masked).doesNotContain("abc.def.ghi", "segredo", "xyz").contains("[REDACTED]");
    }

    @Test
    void jwtTokenValidatorParsesValidAccessTokenAndEnforcesFilialScope() {
        UUID userId = UUID.randomUUID();
        UUID filialId = UUID.randomUUID();
        String jwt = Jwts.builder()
            .setClaims(Map.of("tokenType", "ACCESS", "uid", userId.toString(), "role", "INSTRUMENTADOR", "filialId", filialId.toString()))
            .setSubject("inst1")
            .setIssuedAt(new Date())
            .setExpiration(new Date(System.currentTimeMillis() + 60000L))
            .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)), SignatureAlgorithm.HS256)
            .compact();

        JwtTokenValidator validator = new JwtTokenValidator(SECRET);
        AuthenticatedActor actor = validator.parseAccessToken(jwt).orElseThrow();
        assertThat(actor.login()).isEqualTo("inst1");
        assertThat(actor.canAccessFilial(filialId)).isTrue();
        assertThat(actor.canAccessFilial(UUID.randomUUID())).isFalse();
        assertThat(actor.parsedUserIdOrNull()).isEqualTo(userId);
    }
}
