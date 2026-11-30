package com.fabrica.integration.config;

import com.fabrica.integration.messaging.IntegrationEnvelope;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringSerializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.serializer.JsonSerializer;
import org.springframework.util.backoff.FixedBackOff;

import java.util.HashMap;
import java.util.Map;

@Configuration
public class KafkaConfig {

    private static final Logger log = LoggerFactory.getLogger(KafkaConfig.class);

    @Value("${spring.kafka.bootstrap-servers:localhost:9092}")
    private String bootstrapServers;

    @Value("${integration.kafka.error-handler.backoff-ms:1000}")
    private long errorBackoffMs;

    @Value("${integration.kafka.error-handler.max-retries:2}")
    private long errorMaxRetries;

    @Bean
    public ProducerFactory<String, IntegrationEnvelope> integrationProducerFactory(ObjectMapper objectMapper) {
        Map<String, Object> config = new HashMap<>();
        config.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        config.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        config.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, JsonSerializer.class);

        JsonSerializer<IntegrationEnvelope> serializer = new JsonSerializer<>(objectMapper);
        serializer.setAddTypeInfo(false);

        return new DefaultKafkaProducerFactory<>(config, new StringSerializer(), serializer);
    }

    @Bean
    public KafkaTemplate<String, IntegrationEnvelope> integrationKafkaTemplate(
        ProducerFactory<String, IntegrationEnvelope> integrationProducerFactory
    ) {
        KafkaTemplate<String, IntegrationEnvelope> template = new KafkaTemplate<>(integrationProducerFactory);
        template.setObservationEnabled(true);
        return template;
    }

    @Bean
    public ProducerFactory<String, String> stringProducerFactory() {
        Map<String, Object> config = new HashMap<>();
        config.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        config.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        config.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        return new DefaultKafkaProducerFactory<>(config);
    }

    @Bean("stringKafkaTemplate")
    public KafkaTemplate<String, String> stringKafkaTemplate(
        ProducerFactory<String, String> stringProducerFactory
    ) {
        KafkaTemplate<String, String> template = new KafkaTemplate<>(stringProducerFactory);
        template.setObservationEnabled(true);
        return template;
    }

    @Bean
    public CommonErrorHandler kafkaErrorHandler(
        @Qualifier("stringKafkaTemplate") KafkaTemplate<String, String> stringKafkaTemplate
    ) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(
            stringKafkaTemplate,
            (record, ex) -> {
                log.error(
                    "Mensagem encaminhada para DLT ({}.DLT) após esgotar retentativas: {}",
                    record.topic(), ex.getMessage(), ex
                );
                return new TopicPartition(record.topic() + ".DLT", record.partition());
            }
        );
        return new DefaultErrorHandler(recoverer, new FixedBackOff(errorBackoffMs, errorMaxRetries));
    }
}
