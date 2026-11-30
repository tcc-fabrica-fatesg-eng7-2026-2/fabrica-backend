package com.fabrica.notification.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Map;

@Component
public class WebhookNotificationSender {

    private final RestClient restClient;

    public WebhookNotificationSender(
        RestClient.Builder builder,
        @Value("${notification.webhook.connect-timeout-ms:3000}") int connectTimeoutMs,
        @Value("${notification.webhook.read-timeout-ms:5000}") int readTimeoutMs
    ) {
        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(connectTimeoutMs);
        rf.setReadTimeout(readTimeoutMs);
        this.restClient = builder.requestFactory(rf).build();
    }

    public void send(String url, String secretHeader, Map<String, Object> payload) {
        RestClient.RequestBodySpec spec = restClient.post()
            .uri(url)
            .contentType(MediaType.APPLICATION_JSON);
        if (secretHeader != null && !secretHeader.isBlank()) {
            spec = spec.header("X-Webhook-Secret", secretHeader);
        }
        spec.body(payload).retrieve().toBodilessEntity();
    }
}
