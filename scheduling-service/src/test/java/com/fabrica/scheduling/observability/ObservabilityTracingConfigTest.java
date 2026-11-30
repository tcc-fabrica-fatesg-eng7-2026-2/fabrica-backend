package com.fabrica.scheduling.observability;

import com.fabrica.scheduling.messaging.SagaEnvelope;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class ObservabilityTracingConfigTest {

    @Autowired
    private KafkaTemplate<String, SagaEnvelope> sagaKafkaTemplate;

    @Autowired
    private Environment environment;

    @Test
    void kafkaTemplateEnablesObservationAndTestProfileDisablesExternalOtlpExport() {
        assertThat(ReflectionTestUtils.getField(sagaKafkaTemplate, "observationEnabled")).isEqualTo(true);
        assertThat(environment.getProperty("management.tracing.enabled", Boolean.class)).isFalse();
        assertThat(environment.getProperty("management.otlp.metrics.export.enabled", Boolean.class)).isFalse();
    }
}
