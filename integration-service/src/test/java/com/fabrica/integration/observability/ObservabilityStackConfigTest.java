package com.fabrica.integration.observability;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class ObservabilityStackConfigTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void separateDevAndProdComposesAndConfigsExistWithRequiredHardeningAndLogFiltering() throws Exception {
        Path root = Path.of("..").toAbsolutePath().normalize();

        Path devCompose = root.resolve("docker-compose.observability.dev.yml");
        Path prodCompose = root.resolve("docker-compose.observability.prod.yml");
        Path prodEnvExample = root.resolve(".env.observability.prod.example");
        assertThat(devCompose).exists();
        assertThat(prodCompose).exists();
        assertThat(prodEnvExample).exists();

        String devYaml = Files.readString(devCompose);
        String prodYaml = Files.readString(prodCompose);

        assertThat(devYaml).contains("otel-collector", "tempo", "prometheus", "loki", "grafana");
        assertThat(prodYaml).contains("observability-internal", "internal: true");
        assertThat(prodYaml).contains("GRAFANA_ADMIN_USER:?", "GRAFANA_ADMIN_PASSWORD:?");
        assertThat(prodYaml).contains("limits:", "restart: unless-stopped", "healthcheck:");

        String devCollector = Files.readString(root.resolve("infra/observability/dev/otel-collector-config.yaml"));
        String prodCollector = Files.readString(root.resolve("infra/observability/prod/otel-collector-config.yaml"));
        assertThat(devCollector).contains("filter/logs_error_only", "SEVERITY_NUMBER_ERROR", "transform/redact_secrets");
        assertThat(prodCollector).contains("memory_limiter", "tail_sampling", "filter/logs_error_only", "SEVERITY_NUMBER_ERROR", "transform/redact_secrets");

        String datasources = Files.readString(root.resolve("infra/observability/grafana/provisioning/datasources/datasources.yaml"));
        assertThat(datasources).contains("fabrica-prometheus", "fabrica-tempo", "fabrica-loki", "tracesToLogsV2", "trace_id");

        JsonNode overview = objectMapper.readTree(Files.readString(
            root.resolve("infra/observability/grafana/provisioning/dashboards/fabrica-overview.json")));
        JsonNode saga = objectMapper.readTree(Files.readString(
            root.resolve("infra/observability/grafana/provisioning/dashboards/fabrica-saga-integration.json")));
        assertThat(overview.path("uid").asText()).isEqualTo("fabrica-overview");
        assertThat(saga.path("uid").asText()).isEqualTo("fabrica-saga-integration");
    }
}
