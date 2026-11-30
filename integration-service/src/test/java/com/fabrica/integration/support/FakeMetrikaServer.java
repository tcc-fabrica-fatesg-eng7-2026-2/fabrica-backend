package com.fabrica.integration.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

public class FakeMetrikaServer implements AutoCloseable {

    private final HttpServer server;
    private final ObjectMapper mapper = new ObjectMapper();

    private final AtomicInteger tokenSeq = new AtomicInteger(0);
    private final AtomicInteger loginCount = new AtomicInteger(0);
    private final AtomicInteger equipmentSeq = new AtomicInteger(1000);
    private final AtomicInteger calibrationSeq = new AtomicInteger(5000);
    private final AtomicInteger bookingPostCount = new AtomicInteger(0);
    private final AtomicInteger transientFailuresRemaining = new AtomicInteger(0);
    private final AtomicBoolean forceBookingUnavailable = new AtomicBoolean(false);
    private final AtomicReference<String> activeToken = new AtomicReference<>(null);
    private final AtomicReference<String> lastIdempotencyKey = new AtomicReference<>(null);

    private final Map<Integer, Map<String, Object>> equipments = new ConcurrentHashMap<>();
    private final Map<Integer, Map<String, Object>> calibrations = new ConcurrentHashMap<>();
    private final Map<String, Integer> idempotencyKeys = new ConcurrentHashMap<>();
    private final Set<Integer> failingCalibrationReads = ConcurrentHashMap.newKeySet();
    private final Set<Integer> deletedCalibrationIds = ConcurrentHashMap.newKeySet();

    public Set<Integer> getDeletedCalibrationIds() {
        return deletedCalibrationIds;
    }

    public FakeMetrikaServer() throws IOException {
        this.server = HttpServer.create(new InetSocketAddress(0), 0);
        this.server.createContext("/api/v1/auth/token", this::handleAuth);
        this.server.createContext("/api/v1/equipamentos", this::handleEquipamentos);
        this.server.createContext("/api/v1/calibracoes", this::handleCalibracoes);
        this.server.start();
    }

    public String baseUrl() {
        return "http://localhost:" + server.getAddress().getPort() + "/api/v1";
    }

    public int getLoginCount() {
        return loginCount.get();
    }

    public int getBookingPostCount() {
        return bookingPostCount.get();
    }

    public String getLastIdempotencyKey() {
        return lastIdempotencyKey.get();
    }

    public String getActiveToken() {
        return activeToken.get();
    }

    public void expireCurrentToken() {
        activeToken.set("expired-invalidated-token");
    }

    public void failNextCallsWith503(int count) {
        transientFailuresRemaining.set(count);
    }

    public void setForceBookingUnavailable(boolean unavailable) {
        forceBookingUnavailable.set(unavailable);
    }

    public void setCalibrationReadFailure(int calibrationId, boolean fail) {
        if (fail) {
            failingCalibrationReads.add(calibrationId);
        } else {
            failingCalibrationReads.remove(calibrationId);
        }
    }

    public int seedEquipment(String tag) {
        int id = equipmentSeq.incrementAndGet();
        Map<String, Object> eq = new LinkedHashMap<>();
        eq.put("id", id);
        eq.put("tag", tag);
        eq.put("cliente_id", 1213);
        eq.put("classificacao", 30);
        equipments.put(id, eq);
        return id;
    }

    public int seedCalibration(int equipmentId, int situacao, String certificado, String dataCalibracao, String dataCertificado, String conformidade) {
        int id = calibrationSeq.incrementAndGet();
        Map<String, Object> cal = new LinkedHashMap<>();
        cal.put("id", id);
        cal.put("equipamento_id", equipmentId);
        cal.put("situacao", situacao);
        cal.put("certificado", certificado);
        cal.put("data_calibracao", dataCalibracao);
        cal.put("data_certificado", dataCertificado);
        cal.put("conformidade", conformidade);
        cal.put("certificado_arquivo_url", certificado != null ? baseUrl() + "/calibracoes/" + id + "/certificado" : null);
        calibrations.put(id, cal);
        return id;
    }

    public void finishCalibration(int calibrationId, String certificado, String dataCalibracao, String dataCertificado, String conformidade) {
        Map<String, Object> cal = calibrations.get(calibrationId);
        if (cal == null) {
            throw new IllegalArgumentException("Calibration not found: " + calibrationId);
        }
        cal.put("situacao", 99);
        cal.put("certificado", certificado);
        cal.put("data_calibracao", dataCalibracao);
        cal.put("data_certificado", dataCertificado);
        cal.put("conformidade", conformidade);
        cal.put("certificado_arquivo_url", certificado != null ? baseUrl() + "/calibracoes/" + calibrationId + "/certificado" : null);
    }

    public void reset() {
        tokenSeq.set(0);
        loginCount.set(0);
        bookingPostCount.set(0);
        transientFailuresRemaining.set(0);
        forceBookingUnavailable.set(false);
        activeToken.set(null);
        lastIdempotencyKey.set(null);
        equipments.clear();
        calibrations.clear();
        idempotencyKeys.clear();
        failingCalibrationReads.clear();
        deletedCalibrationIds.clear();
    }

    private void handleAuth(HttpExchange exchange) throws IOException {
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJson(exchange, 405, Map.of("detail", "Method Not Allowed"));
            return;
        }
        JsonNode body = mapper.readTree(exchange.getRequestBody());
        String user = body.path("username").asText("");
        String pass = body.path("password").asText("");
        if (!"667de2b4".equals(user) || !"calibre123".equals(pass)) {
            sendJson(exchange, 401, Map.of("detail", "Credenciais inválidas"));
            return;
        }
        loginCount.incrementAndGet();
        String newToken = "secret-metrika-jwt-" + tokenSeq.incrementAndGet();
        activeToken.set(newToken);
        sendJson(exchange, 200, Map.of(
            "data", Map.of("access_token", newToken, "token_type", "bearer"),
            "meta", Map.of()
        ));
    }

    private void handleEquipamentos(HttpExchange exchange) throws IOException {
        if (!isAuthorized(exchange)) {
            sendJson(exchange, 401, Map.of("detail", "Token expirado ou inválido"));
            return;
        }
        if (consumeTransientFailure()) {
            sendJson(exchange, 503, Map.of("detail", "Serviço temporariamente indisponível"));
            return;
        }

        if ("GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            String query = extractQueryParam(exchange.getRequestURI().getRawQuery(), "q");
            List<Map<String, Object>> list = new ArrayList<>();
            for (Map<String, Object> eq : equipments.values()) {
                String tag = String.valueOf(eq.get("tag"));
                if (query == null || query.isBlank()
                    || tag.toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT))) {
                    list.add(eq);
                }
            }
            sendJson(exchange, 200, Map.of("data", list, "meta", Map.of("total", list.size())));
            return;
        }

        if ("POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            JsonNode body = mapper.readTree(exchange.getRequestBody());
            int classificacao = body.path("classificacao").asInt(0);
            if (classificacao == 30 && (!body.has("cliente_id") || body.get("cliente_id").isNull())) {
                sendJson(exchange, 422, Map.of("detail", "cliente_id é obrigatório para classificacao=30"));
                return;
            }
            int id = equipmentSeq.incrementAndGet();
            Map<String, Object> eq = new LinkedHashMap<>();
            eq.put("id", id);
            eq.put("tag", body.path("tag").asText());
            eq.put("cliente_id", body.path("cliente_id").asInt());
            eq.put("classificacao", classificacao);
            equipments.put(id, eq);
            sendJson(exchange, 201, Map.of("data", eq, "meta", Map.of()));
            return;
        }

        sendJson(exchange, 405, Map.of("detail", "Method Not Allowed"));
    }

    private void handleCalibracoes(HttpExchange exchange) throws IOException {
        if (!isAuthorized(exchange)) {
            sendJson(exchange, 401, Map.of("detail", "Token expirado ou inválido"));
            return;
        }

        String path = exchange.getRequestURI().getPath();
        if ("POST".equalsIgnoreCase(exchange.getRequestMethod()) && "/api/v1/calibracoes".equals(path)) {
            if (forceBookingUnavailable.get() || consumeTransientFailure()) {
                sendJson(exchange, 503, Map.of("detail", "Metrika indisponível para novas calibrações"));
                return;
            }
            String idempotencyKey = exchange.getRequestHeaders().getFirst("Idempotency-Key");
            if (idempotencyKey != null) {
                lastIdempotencyKey.set(idempotencyKey);
                Integer existingId = idempotencyKeys.get(idempotencyKey);
                if (existingId != null && calibrations.containsKey(existingId)) {
                    sendJson(exchange, 200, Map.of("data", calibrations.get(existingId), "meta", Map.of()));
                    return;
                }
            }
            bookingPostCount.incrementAndGet();
            JsonNode body = mapper.readTree(exchange.getRequestBody());
            int id = calibrationSeq.incrementAndGet();
            Map<String, Object> cal = new LinkedHashMap<>();
            cal.put("id", id);
            cal.put("equipamento_id", body.path("equipamento_id").asInt());
            cal.put("situacao", body.path("situacao").asInt(10));
            cal.put("data_calibracao", body.path("data_calibracao").asText(null));
            cal.put("certificado", null);
            cal.put("data_certificado", null);
            cal.put("conformidade", null);
            cal.put("certificado_arquivo_url", null);
            calibrations.put(id, cal);
            if (idempotencyKey != null) {
                idempotencyKeys.put(idempotencyKey, id);
            }
            sendJson(exchange, 201, Map.of("data", cal, "meta", Map.of()));
            return;
        }

        if ("GET".equalsIgnoreCase(exchange.getRequestMethod()) && path.startsWith("/api/v1/calibracoes/")) {
            String suffix = path.substring("/api/v1/calibracoes/".length());
            if (suffix.endsWith("/certificado")) {
                int id = Integer.parseInt(suffix.substring(0, suffix.length() - "/certificado".length()));
                if (failingCalibrationReads.contains(id) || consumeTransientFailure()) {
                    sendJson(exchange, 503, Map.of("detail", "Erro temporário ao baixar PDF " + id));
                    return;
                }
                Map<String, Object> cal = calibrations.get(id);
                if (cal == null) {
                    sendJson(exchange, 404, Map.of("detail", "Calibração não encontrada"));
                    return;
                }
                byte[] pdfBytes = ("%PDF-1.4\n% Fake Metrika Certificate " + cal.get("certificado") + "\n%%EOF\n")
                    .getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/pdf");
                exchange.getResponseHeaders().set("Content-Disposition", "attachment; filename=\"certificado-" + id + ".pdf\"");
                exchange.sendResponseHeaders(200, pdfBytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(pdfBytes);
                }
                return;
            }
            int id = Integer.parseInt(suffix);
            if (failingCalibrationReads.contains(id) || consumeTransientFailure()) {
                sendJson(exchange, 503, Map.of("detail", "Erro temporário ao consultar calibração " + id));
                return;
            }
            Map<String, Object> cal = calibrations.get(id);
            if (cal == null) {
                sendJson(exchange, 404, Map.of("detail", "Calibração não encontrada"));
                return;
            }
            sendJson(exchange, 200, Map.of("data", cal, "meta", Map.of()));
            return;
        }

        if ("DELETE".equalsIgnoreCase(exchange.getRequestMethod()) && path.startsWith("/api/v1/calibracoes/")) {
            String suffix = path.substring("/api/v1/calibracoes/".length());
            int id = Integer.parseInt(suffix);
            if (consumeTransientFailure()) {
                sendJson(exchange, 503, Map.of("detail", "Erro temporário ao cancelar calibração " + id));
                return;
            }
            Map<String, Object> removed = calibrations.remove(id);
            if (removed == null) {
                sendJson(exchange, 404, Map.of("detail", "Calibração não encontrada"));
                return;
            }
            deletedCalibrationIds.add(id);
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
            return;
        }

        sendJson(exchange, 404, Map.of("detail", "Endpoint não encontrado"));
    }

    private boolean isAuthorized(HttpExchange exchange) {
        String auth = exchange.getRequestHeaders().getFirst("Authorization");
        String current = activeToken.get();
        return current != null && auth != null && auth.equals("Bearer " + current);
    }

    private boolean consumeTransientFailure() {
        while (true) {
            int cur = transientFailuresRemaining.get();
            if (cur <= 0) {
                return false;
            }
            if (transientFailuresRemaining.compareAndSet(cur, cur - 1)) {
                return true;
            }
        }
    }

    private String extractQueryParam(String rawQuery, String name) {
        if (rawQuery == null || rawQuery.isBlank()) {
            return null;
        }
        for (String pair : rawQuery.split("&")) {
            String[] kv = pair.split("=", 2);
            if (kv.length == 2 && name.equals(kv[0])) {
                return URLDecoder.decode(kv[1], StandardCharsets.UTF_8);
            }
        }
        return null;
    }

    private void sendJson(HttpExchange exchange, int status, Object body) throws IOException {
        byte[] bytes = mapper.writeValueAsBytes(body);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
