package com.fabrica.gateway.exception;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.web.reactive.error.ErrorWebExceptionHandler;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeoutException;

@Component
@Order(-2)
public class GatewayErrorWebExceptionHandler implements ErrorWebExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GatewayErrorWebExceptionHandler.class);

    private final ObjectMapper objectMapper;

    public GatewayErrorWebExceptionHandler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable ex) {
        if (exchange.getResponse().isCommitted()) {
            return Mono.error(ex);
        }

        String path = exchange.getRequest().getURI().getPath();
        HttpStatus status;
        String slug;
        String title;
        String detail;

        if (hasCause(ex, TimeoutException.class)) {
            status = HttpStatus.GATEWAY_TIMEOUT;
            slug = "gateway-timeout";
            title = "Tempo limite excedido";
            detail = "O microserviço de destino não respondeu dentro do prazo.";
            log.error("Gateway timeout em {}: {}", path, ex.getMessage());
        } else if (hasCause(ex, IOException.class)) {
            status = HttpStatus.SERVICE_UNAVAILABLE;
            slug = "service-unavailable";
            title = "Serviço indisponível";
            detail = "O microserviço de destino está temporariamente indisponível.";
            log.error("Downstream indisponível em {}: {}", path, ex.getMessage());
        } else if (ex instanceof ResponseStatusException rse) {
            status = HttpStatus.resolve(rse.getStatusCode().value());
            if (status == null) {
                status = HttpStatus.INTERNAL_SERVER_ERROR;
            }
            slug = status == HttpStatus.NOT_FOUND ? "route-not-found" : "gateway-error";
            title = status.getReasonPhrase();
            detail = status == HttpStatus.NOT_FOUND
                ? "Rota não encontrada no API Gateway."
                : "Erro ao processar a requisição no API Gateway.";
            if (status.is5xxServerError()) {
                log.error("Erro gateway {} em {}: {}", status.value(), path, ex.getMessage(), ex);
            }
        } else {
            status = HttpStatus.INTERNAL_SERVER_ERROR;
            slug = "internal-error";
            title = "Erro interno no servidor";
            detail = "Ocorreu um erro interno inesperado no API Gateway.";
            log.error("Erro interno inesperado no API Gateway em {}: {}", path, ex.getMessage(), ex);
        }

        exchange.getResponse().setStatusCode(status);
        exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", "https://fabrica.local/problems/" + slug);
        body.put("title", title);
        body.put("status", status.value());
        body.put("detail", detail);
        body.put("instance", path);
        body.put("timestamp", Instant.now().toString());

        byte[] bytes;
        try {
            bytes = objectMapper.writeValueAsBytes(body);
        } catch (Exception jsonEx) {
            bytes = ("{\"status\":" + status.value() + ",\"title\":\"Gateway error\"}").getBytes(StandardCharsets.UTF_8);
        }
        DataBuffer buffer = exchange.getResponse().bufferFactory().wrap(bytes);
        return exchange.getResponse().writeWith(Mono.just(buffer));
    }

    private boolean hasCause(Throwable ex, Class<? extends Throwable> target) {
        Throwable cur = ex;
        while (cur != null) {
            if (target.isInstance(cur)) {
                return true;
            }
            cur = cur.getCause();
        }
        return false;
    }
}
