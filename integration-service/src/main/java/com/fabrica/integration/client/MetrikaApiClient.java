package com.fabrica.integration.client;

import com.fabrica.integration.config.MetrikaProperties;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

@Component
public class MetrikaApiClient {

    private final MetrikaProperties properties;
    private final RestClient restClient;
    private final AtomicReference<String> cachedToken = new AtomicReference<>(null);
    private final Object authLock = new Object();

    @Autowired
    public MetrikaApiClient(MetrikaProperties properties, RestClient.Builder restClientBuilder) {
        this.properties = properties;
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(properties.getConnectTimeoutMs());
        requestFactory.setReadTimeout(properties.getReadTimeoutMs());
        this.restClient = restClientBuilder
            .requestFactory(requestFactory)
            .build();
    }

    public MetrikaApiClient(MetrikaProperties properties) {
        this(properties, RestClient.builder());
    }

    public void clearCachedToken() {
        cachedToken.set(null);
    }

    public Optional<String> findEquipmentIdByTag(String tag) {
        JsonNode root = executeWithAuthAndRetry(token -> restClient.get()
            .uri(baseUrl() + "/equipamentos?q={tag}&page_size=20", tag)
            .header("Authorization", "Bearer " + token)
            .retrieve()
            .body(JsonNode.class));

        if (root == null || !root.has("data") || !root.get("data").isArray()) {
            return Optional.empty();
        }
        for (JsonNode item : root.get("data")) {
            String itemTag = item.path("tag").asText("");
            if (itemTag.equalsIgnoreCase(tag) && item.has("id") && !item.get("id").isNull()) {
                return Optional.of(item.get("id").asText());
            }
        }
        return Optional.empty();
    }

    public String createEquipment(
        String tag,
        String localizacao,
        Integer periodicidadeDias,
        String terceirizadaCodigoExterno
    ) {
        int clientId = parseClientId(terceirizadaCodigoExterno);
        int periodicidade = (periodicidadeDias != null && periodicidadeDias > 0) ? periodicidadeDias : 365;

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("cliente_id", clientId);
        body.put("tipo_equipamento_id", properties.getDefaultTipoEquipamentoId());
        body.put("fabricante_id", properties.getDefaultFabricanteId());
        body.put("tag", tag);
        body.put("local", (localizacao != null && !localizacao.isBlank()) ? localizacao : "PLANTA");
        body.put("periodicidade", periodicidade);
        body.put("tipo_periodicidade", "normal");
        body.put("flag_controlado", true);
        body.put("classificacao", properties.getClassificacaoPadrao());

        JsonNode root = executeWithAuthAndRetry(token -> restClient.post()
            .uri(baseUrl() + "/equipamentos")
            .header("Authorization", "Bearer " + token)
            .contentType(MediaType.APPLICATION_JSON)
            .body(body)
            .retrieve()
            .body(JsonNode.class));

        JsonNode idNode = root != null ? root.path("data").path("id") : null;
        if (idNode == null || idNode.isMissingNode() || idNode.isNull()) {
            throw new MetrikaClientException("Resposta inválida do Metrika ao cadastrar equipamento.", 502, false);
        }
        return idNode.asText();
    }

    public String openCalibration(
        String externalEquipmentId,
        LocalDate dataPrevista,
        String localizacao,
        String idempotencyKey
    ) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("equipamento_id", Integer.parseInt(externalEquipmentId));
        body.put("situacao", 10);
        body.put("data_calibracao", (dataPrevista != null ? dataPrevista : LocalDate.now()).toString());
        body.put("local", (localizacao != null && !localizacao.isBlank()) ? localizacao : "LABORATORIO");
        body.put("tipo_certificado", "Rastreado");
        body.put("flag_externa", false);

        JsonNode root = executeWithAuthAndRetry(token -> {
            RestClient.RequestBodySpec spec = restClient.post()
                .uri(baseUrl() + "/calibracoes")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON);
            if (idempotencyKey != null && !idempotencyKey.isBlank()) {
                spec = spec.header("Idempotency-Key", idempotencyKey);
            }
            return spec.body(body).retrieve().body(JsonNode.class);
        });

        JsonNode idNode = root != null ? root.path("data").path("id") : null;
        if (idNode == null || idNode.isMissingNode() || idNode.isNull()) {
            throw new MetrikaClientException("Resposta inválida do Metrika ao abrir calibração.", 502, false);
        }
        return idNode.asText();
    }

    public MetrikaCalibrationStatus fetchCalibrationStatus(String externalCalibrationId) {
        JsonNode root = executeWithAuthAndRetry(token -> restClient.get()
            .uri(baseUrl() + "/calibracoes/{id}", externalCalibrationId)
            .header("Authorization", "Bearer " + token)
            .retrieve()
            .body(JsonNode.class));

        JsonNode data = root != null ? root.path("data") : null;
        if (data == null || data.isMissingNode() || data.isNull()) {
            throw new MetrikaClientException("Resposta inválida do Metrika ao consultar calibração.", 502, false);
        }

        int situacao = data.path("situacao").asInt(0);
        String numeroCertificado = textOrNull(data, "certificado");
        LocalDate dataCalibracao = parseDateOrNull(textOrNull(data, "data_calibracao"));
        LocalDate dataEmissao = parseDateOrNull(textOrNull(data, "data_certificado"));
        String conformidade = textOrNull(data, "conformidade");
        String urlPdf = textOrNull(data, "certificado_arquivo_url");
        if ((urlPdf == null || urlPdf.isBlank()) && numeroCertificado != null && !numeroCertificado.isBlank()) {
            urlPdf = baseUrl() + "/calibracoes/" + externalCalibrationId + "/certificado";
        }

        return new MetrikaCalibrationStatus(
            externalCalibrationId,
            situacao,
            numeroCertificado,
            dataCalibracao,
            dataEmissao != null ? dataEmissao : dataCalibracao,
            conformidade,
            urlPdf
        );
    }

    public byte[] downloadCertificatePdf(String externalCalibrationId) {
        byte[] pdf = executeWithAuthAndRetry(token -> restClient.get()
            .uri(baseUrl() + "/calibracoes/{id}/certificado", externalCalibrationId)
            .header("Authorization", "Bearer " + token)
            .retrieve()
            .body(byte[].class));
        if (pdf == null || pdf.length == 0) {
            throw new MetrikaClientException("Certificado PDF retornado vazio pelo sistema externo Metrika.", 502, false);
        }
        return pdf;
    }

    public boolean cancelCalibration(String externalCalibrationId) {
        return executeWithAuthAndRetry(token -> {
            try {
                restClient.delete()
                    .uri(baseUrl() + "/calibracoes/{id}", externalCalibrationId)
                    .header("Authorization", "Bearer " + token)
                    .retrieve()
                    .toBodilessEntity();
                return true;
            } catch (HttpClientErrorException.NotFound ex) {
                return true;
            }
        });
    }

    public String sanitize(String message) {
        if (message == null || message.isBlank()) {
            return "Erro na comunicação com o sistema externo Metrika.";
        }
        String sanitized = message;
        if (properties.getPassword() != null && !properties.getPassword().isBlank()) {
            sanitized = sanitized.replace(properties.getPassword(), "***");
        }
        String token = cachedToken.get();
        if (token != null && !token.isBlank()) {
            sanitized = sanitized.replace(token, "***");
        }
        sanitized = sanitized.replaceAll("(?i)Bearer\\s+\\S+", "Bearer ***");
        return sanitized.length() > 480 ? sanitized.substring(0, 480) : sanitized;
    }

    private <T> T executeWithAuthAndRetry(Function<String, T> call) {
        int maxAttempts = Math.max(1, properties.getMaxRetries());
        boolean reauthenticated = false;
        MetrikaClientException lastError = null;

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            String token = obtainToken(false);
            try {
                return call.apply(token);
            } catch (HttpClientErrorException.Unauthorized ex) {
                if (!reauthenticated) {
                    reauthenticated = true;
                    obtainToken(true);
                    attempt--;
                    continue;
                }
                throw new MetrikaClientException(
                    "Falha de autenticação (HTTP 401) junto ao sistema externo Metrika.",
                    401,
                    false
                );
            } catch (HttpServerErrorException ex) {
                int code = ex.getStatusCode().value();
                lastError = new MetrikaClientException(
                    sanitize("Sistema externo Metrika retornou erro temporário HTTP " + code + "."),
                    code,
                    true,
                    ex
                );
                if (attempt < maxAttempts) {
                    sleepRetry();
                    continue;
                }
                throw lastError;
            } catch (ResourceAccessException ex) {
                lastError = new MetrikaClientException(
                    sanitize("Indisponibilidade ou timeout ao conectar ao sistema externo Metrika."),
                    503,
                    true,
                    ex
                );
                if (attempt < maxAttempts) {
                    sleepRetry();
                    continue;
                }
                throw lastError;
            } catch (RestClientResponseException ex) {
                int code = ex.getStatusCode().value();
                throw new MetrikaClientException(
                    sanitize("Sistema externo Metrika rejeitou a requisição com HTTP " + code + "."),
                    code,
                    false,
                    ex
                );
            }
        }
        throw lastError != null ? lastError
            : new MetrikaClientException("Falha desconhecida na integração Metrika.", 500, false);
    }

    private String obtainToken(boolean forceRefresh) {
        String existing = cachedToken.get();
        if (!forceRefresh && existing != null && !existing.isBlank()) {
            return existing;
        }
        synchronized (authLock) {
            existing = cachedToken.get();
            if (!forceRefresh && existing != null && !existing.isBlank()) {
                return existing;
            }
            try {
                Map<String, String> payload = Map.of(
                    "username", properties.getUsername(),
                    "password", properties.getPassword()
                );
                JsonNode root = restClient.post()
                    .uri(baseUrl() + "/auth/token")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .body(JsonNode.class);

                String token = root != null ? textOrNull(root.path("data"), "access_token") : null;
                if (token == null || token.isBlank()) {
                    throw new MetrikaClientException("Token de acesso ausente na resposta de autenticação do Metrika.", 502, false);
                }
                cachedToken.set(token);
                return token;
            } catch (MetrikaClientException ex) {
                throw ex;
            } catch (RestClientResponseException ex) {
                int code = ex.getStatusCode().value();
                throw new MetrikaClientException(
                    "Falha ao autenticar no sistema externo Metrika (HTTP " + code + ").",
                    code,
                    code >= 500
                );
            } catch (ResourceAccessException ex) {
                throw new MetrikaClientException(
                    "Timeout ou falha de conexão durante autenticação no sistema externo Metrika.",
                    503,
                    true,
                    ex
                );
            }
        }
    }

    private int parseClientId(String terceirizadaCodigoExterno) {
        if (terceirizadaCodigoExterno != null && !terceirizadaCodigoExterno.isBlank()) {
            try {
                return Integer.parseInt(terceirizadaCodigoExterno.trim());
            } catch (NumberFormatException ignored) {
                // fallback to default client id
            }
        }
        return properties.getDefaultClientId();
    }

    private String baseUrl() {
        String raw = properties.getBaseUrl();
        return raw.endsWith("/") ? raw.substring(0, raw.length() - 1) : raw;
    }

    private String textOrNull(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) {
            return null;
        }
        String text = node.get(field).asText();
        return text.isBlank() ? null : text;
    }

    private LocalDate parseDateOrNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String datePart = value.length() >= 10 ? value.substring(0, 10) : value;
        return LocalDate.parse(datePart);
    }

    private void sleepRetry() {
        long delay = properties.getRetryDelayMs();
        if (delay <= 0) {
            return;
        }
        try {
            Thread.sleep(delay);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}
