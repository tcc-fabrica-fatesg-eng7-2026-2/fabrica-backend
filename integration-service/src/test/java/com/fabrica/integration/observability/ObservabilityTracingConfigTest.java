package com.fabrica.integration.observability;

import com.fabrica.integration.client.MetrikaApiClient;
import com.fabrica.integration.messaging.IntegrationEnvelope;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestClient;

import java.lang.reflect.Constructor;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class ObservabilityTracingConfigTest {

    @Autowired
    private KafkaTemplate<String, IntegrationEnvelope> integrationKafkaTemplate;

    @Autowired
    private Environment environment;

    @Test
    void kafkaTemplateAndMetrikaClientSupportObservationAndTestProfileDisablesExternalExport() {
        assertThat(ReflectionTestUtils.getField(integrationKafkaTemplate, "observationEnabled")).isEqualTo(true);

        boolean hasRestClientBuilderCtor = Arrays.stream(MetrikaApiClient.class.getConstructors())
            .map(Constructor::getParameterTypes)
            .anyMatch(params -> Arrays.asList(params).contains(RestClient.Builder.class));
        assertThat(hasRestClientBuilderCtor)
            .as("MetrikaApiClient deve injetar RestClient.Builder do Spring para propagação W3C traceparent")
            .isTrue();

        assertThat(environment.getProperty("management.tracing.enabled", Boolean.class)).isFalse();
        assertThat(environment.getProperty("management.otlp.metrics.export.enabled", Boolean.class)).isFalse();
    }
}
