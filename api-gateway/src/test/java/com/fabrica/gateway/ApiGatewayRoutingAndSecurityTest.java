package com.fabrica.gateway;

import com.fabrica.gateway.filter.InMemoryRateLimitFilter;
import com.sun.net.httpserver.HttpServer;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Date;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = {
    "gateway.rate-limit.enabled=true",
    "gateway.rate-limit.requests-per-second=1",
    "gateway.rate-limit.burst-capacity=3",
    "management.tracing.enabled=false",
    "management.otlp.metrics.export.enabled=false"
})
class ApiGatewayRoutingAndSecurityTest {

    private static final String TEST_SECRET = "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970";
    private static HttpServer downstreamServer;

    @DynamicPropertySource
    static void registerDownstreams(DynamicPropertyRegistry registry) throws IOException {
        if (downstreamServer == null) {
            downstreamServer = HttpServer.create(new InetSocketAddress(0), 0);
            downstreamServer.createContext("/api/v1/", exchange -> {
                String corr = exchange.getRequestHeaders().getFirst("X-Correlation-Id");
                String body = "{\"routed\":true,\"path\":\"" + exchange.getRequestURI().getPath()
                    + "\",\"correlationId\":\"" + (corr != null ? corr : "") + "\"}";
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(bytes);
                }
            });
            downstreamServer.start();
        }
        String liveUrl = "http://127.0.0.1:" + downstreamServer.getAddress().getPort();
        registry.add("IAM_SERVICE_URL", () -> liveUrl);
        registry.add("EQUIPMENT_SERVICE_URL", () -> liveUrl);
        registry.add("SCHEDULING_SERVICE_URL", () -> liveUrl);
        registry.add("INTEGRATION_SERVICE_URL", () -> liveUrl);
        // Porta fechada para validar fallback 503 RFC 7807
        registry.add("NOTIFICATION_SERVICE_URL", () -> "http://127.0.0.1:1");
    }

    @AfterAll
    static void stopServer() {
        if (downstreamServer != null) {
            downstreamServer.stop(0);
            downstreamServer = null;
        }
    }

    @Autowired
    private WebTestClient webTestClient;

    @Autowired
    private InMemoryRateLimitFilter rateLimitFilter;

    @BeforeEach
    void resetRateLimit() {
        rateLimitFilter.resetBuckets();
    }

    @Test
    void healthEndpointRespondsUpWithoutJwt() {
        webTestClient.get().uri("/api/v1/health")
            .exchange()
            .expectStatus().isOk()
            .expectBody()
            .jsonPath("$.status").isEqualTo("UP")
            .jsonPath("$.service").isEqualTo("api-gateway");
    }

    @Test
    void forwardsPublicAuthRouteWithoutJwtAndInjectsCorrelationId() {
        webTestClient.post().uri("/api/v1/auth/login")
            .exchange()
            .expectStatus().isOk()
            .expectHeader().exists("X-Correlation-Id")
            .expectBody()
            .jsonPath("$.routed").isEqualTo(true)
            .jsonPath("$.path").isEqualTo("/api/v1/auth/login");
    }

    @Test
    void rejectsProtectedRouteWithoutOrInvalidJwtWith401ProblemJson() {
        webTestClient.get().uri("/api/v1/instrumentos")
            .exchange()
            .expectStatus().isUnauthorized()
            .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
            .expectBody()
            .jsonPath("$.status").isEqualTo(401)
            .jsonPath("$.type").isEqualTo("https://fabrica.local/problems/unauthorized");

        webTestClient.get().uri("/api/v1/instrumentos")
            .header(HttpHeaders.AUTHORIZATION, "Bearer invalid.jwt.token")
            .exchange()
            .expectStatus().isUnauthorized()
            .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
    }

    @Test
    void forwardsProtectedRouteWithValidJwtAndPropagatesCorrelationId() {
        String token = buildAccessToken("admin", "ADMINISTRADOR", "-1");
        webTestClient.get().uri("/api/v1/painel/vencimentos")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .header("X-Correlation-Id", "corr-gw-123")
            .exchange()
            .expectStatus().isOk()
            .expectHeader().valueEquals("X-Correlation-Id", "corr-gw-123")
            .expectBody()
            .jsonPath("$.routed").isEqualTo(true)
            .jsonPath("$.correlationId").isEqualTo("corr-gw-123");
    }

    @Test
    void enforcesRateLimitReturning429ProblemJson() {
        String token = buildAccessToken("admin", "ADMINISTRADOR", "-1");
        // burst-capacity = 3 no perfil de teste -> 4a chamada excede
        for (int i = 0; i < 3; i++) {
            webTestClient.get().uri("/api/v1/instrumentos")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .header("X-Forwarded-For", "10.0.0.99")
                .exchange()
                .expectStatus().isOk();
        }
        webTestClient.get().uri("/api/v1/instrumentos")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .header("X-Forwarded-For", "10.0.0.99")
            .exchange()
            .expectStatus().isEqualTo(429)
            .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
            .expectBody()
            .jsonPath("$.status").isEqualTo(429);
    }

    @Test
    void returns503ProblemJsonWhenDownstreamServiceIsUnreachable() {
        String token = buildAccessToken("admin", "ADMINISTRADOR", "-1");
        webTestClient.get().uri("/api/v1/notificacoes")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .exchange()
            .expectStatus().isEqualTo(503)
            .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
            .expectBody()
            .jsonPath("$.status").isEqualTo(503)
            .jsonPath("$.type").isEqualTo("https://fabrica.local/problems/service-unavailable");
    }

    @Test
    void supportsCorsPreflightAndProvidesFailFastProdConfigAndNonRootDockerfile() throws Exception {
        webTestClient.options().uri("/api/v1/instrumentos")
            .header(HttpHeaders.ORIGIN, "http://localhost:3000")
            .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET")
            .exchange()
            .expectStatus().isOk()
            .expectHeader().valueEquals(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:3000");

        String prodYml = Files.readString(Path.of("src/main/resources/application-prod.yml"));
        assertThat(prodYml).contains("${JWT_SECRET}").doesNotContain("${JWT_SECRET:");

        String dockerfile = Files.readString(Path.of("Dockerfile"));
        assertThat(dockerfile).contains("eclipse-temurin:21-jre-alpine").contains("USER fabrica").contains("HEALTHCHECK");
    }

    private String buildAccessToken(String login, String role, String filialId) {
        return Jwts.builder()
            .setSubject(login)
            .claim("uid", UUID.randomUUID().toString())
            .claim("role", role)
            .claim("filialId", filialId)
            .claim("tokenType", "ACCESS")
            .setIssuedAt(new Date())
            .setExpiration(new Date(System.currentTimeMillis() + 300_000))
            .signWith(Keys.hmacShaKeyFor(TEST_SECRET.getBytes(StandardCharsets.UTF_8)), SignatureAlgorithm.HS256)
            .compact();
    }
}
