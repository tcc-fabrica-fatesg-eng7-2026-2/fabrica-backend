package com.fabrica.gateway.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class InMemoryRateLimitFilter implements GlobalFilter, Ordered {

    private static final class Bucket {
        double tokens;
        long lastRefillNanos;

        Bucket(double initialTokens, long nowNanos) {
            this.tokens = initialTokens;
            this.lastRefillNanos = nowNanos;
        }
    }

    private final boolean enabled;
    private final double refillPerSecond;
    private final double capacity;
    private final ObjectMapper objectMapper;
    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();

    public InMemoryRateLimitFilter(
        @Value("${gateway.rate-limit.enabled:true}") boolean enabled,
        @Value("${gateway.rate-limit.requests-per-second:50}") double refillPerSecond,
        @Value("${gateway.rate-limit.burst-capacity:100}") double capacity,
        ObjectMapper objectMapper
    ) {
        this.enabled = enabled;
        this.refillPerSecond = Math.max(0.1, refillPerSecond);
        this.capacity = Math.max(1.0, capacity);
        this.objectMapper = objectMapper;
    }

    public void resetBuckets() {
        buckets.clear();
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        if (!enabled || exchange.getRequest().getMethod() == HttpMethod.OPTIONS) {
            return chain.filter(exchange);
        }
        String path = exchange.getRequest().getURI().getPath();
        if ("/api/v1/health".equals(path) || path.startsWith("/actuator")) {
            return chain.filter(exchange);
        }

        String clientKey = resolveClientKey(exchange);
        if (tryConsume(clientKey)) {
            return chain.filter(exchange);
        }

        return writeTooManyRequests(exchange, path);
    }

    private boolean tryConsume(String key) {
        long now = System.nanoTime();
        Bucket bucket = buckets.computeIfAbsent(key, k -> new Bucket(capacity, now));
        synchronized (bucket) {
            double elapsedSeconds = (now - bucket.lastRefillNanos) / 1_000_000_000.0;
            if (elapsedSeconds > 0) {
                bucket.tokens = Math.min(capacity, bucket.tokens + elapsedSeconds * refillPerSecond);
                bucket.lastRefillNanos = now;
            }
            if (bucket.tokens >= 1.0) {
                bucket.tokens -= 1.0;
                return true;
            }
            return false;
        }
    }

    private String resolveClientKey(ServerWebExchange exchange) {
        String forwarded = exchange.getRequest().getHeaders().getFirst("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        InetSocketAddress addr = exchange.getRequest().getRemoteAddress();
        return addr != null && addr.getAddress() != null ? addr.getAddress().getHostAddress() : "unknown";
    }

    private Mono<Void> writeTooManyRequests(ServerWebExchange exchange, String path) {
        exchange.getResponse().setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
        exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        exchange.getResponse().getHeaders().set("Retry-After", "1");

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", "https://fabrica.local/problems/rate-limit-exceeded");
        body.put("title", "Limite de requisições excedido");
        body.put("status", 429);
        body.put("detail", "Muitas requisições em um curto intervalo. Tente novamente em instantes.");
        body.put("instance", path);
        body.put("timestamp", Instant.now().toString());

        byte[] bytes;
        try {
            bytes = objectMapper.writeValueAsBytes(body);
        } catch (Exception ex) {
            bytes = "{\"status\":429,\"title\":\"Rate limit exceeded\"}".getBytes(StandardCharsets.UTF_8);
        }
        DataBuffer buffer = exchange.getResponse().bufferFactory().wrap(bytes);
        return exchange.getResponse().writeWith(Mono.just(buffer));
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 10;
    }
}
