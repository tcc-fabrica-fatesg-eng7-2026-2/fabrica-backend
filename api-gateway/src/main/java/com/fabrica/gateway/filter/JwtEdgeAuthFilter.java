package com.fabrica.gateway.filter;

import com.fabrica.platform.security.AuthenticatedActor;
import com.fabrica.platform.security.JwtTokenValidator;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

@Component
public class JwtEdgeAuthFilter implements GlobalFilter, Ordered {

    private final JwtTokenValidator jwtValidator;
    private final ObjectMapper objectMapper;

    public JwtEdgeAuthFilter(
        @Value("${jwt.secret}") String jwtSecret,
        ObjectMapper objectMapper
    ) {
        this.jwtValidator = new JwtTokenValidator(jwtSecret);
        this.objectMapper = objectMapper;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        if (exchange.getRequest().getMethod() == HttpMethod.OPTIONS) {
            return chain.filter(exchange);
        }
        String path = exchange.getRequest().getURI().getPath();
        if (isPublicPath(path)) {
            return chain.filter(exchange);
        }

        String authHeader = exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return writeUnauthorized(exchange, path, "Token Bearer ausente no cabeçalho Authorization.");
        }

        String token = authHeader.substring("Bearer ".length()).trim();
        Optional<AuthenticatedActor> actorOpt = jwtValidator.parseAccessToken(token);
        if (actorOpt.isEmpty()) {
            return writeUnauthorized(exchange, path, "Token JWT inválido ou expirado.");
        }

        AuthenticatedActor actor = actorOpt.get();
        ServerHttpRequest mutated = exchange.getRequest().mutate()
            .header("X-Actor-Login", actor.login() != null ? actor.login() : "")
            .header("X-Actor-Role", actor.role() != null ? actor.role() : "")
            .header("X-Actor-Filial", actor.filialId() != null ? actor.filialId() : "")
            .build();
        return chain.filter(exchange.mutate().request(mutated).build());
    }

    private boolean isPublicPath(String path) {
        return "/api/v1/health".equals(path)
            || path.startsWith("/api/v1/auth/")
            || "/api/v1/auth".equals(path)
            || path.startsWith("/actuator/");
    }

    private Mono<Void> writeUnauthorized(ServerWebExchange exchange, String path, String detail) {
        exchange.getResponse().setStatusCode(HttpStatus.UNAUTHORIZED);
        exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", "https://fabrica.local/problems/unauthorized");
        body.put("title", "Não autenticado");
        body.put("status", 401);
        body.put("detail", detail);
        body.put("instance", path);
        body.put("timestamp", Instant.now().toString());

        byte[] bytes;
        try {
            bytes = objectMapper.writeValueAsBytes(body);
        } catch (Exception ex) {
            bytes = "{\"status\":401,\"title\":\"Unauthorized\"}".getBytes(StandardCharsets.UTF_8);
        }
        DataBuffer buffer = exchange.getResponse().bufferFactory().wrap(bytes);
        return exchange.getResponse().writeWith(Mono.just(buffer));
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 20;
    }
}
