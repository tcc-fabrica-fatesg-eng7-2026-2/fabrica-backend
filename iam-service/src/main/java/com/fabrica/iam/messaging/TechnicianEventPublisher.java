package com.fabrica.iam.messaging;

import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class TechnicianEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(TechnicianEventPublisher.class);

    private final KafkaTemplate<String, TechnicianEvent> kafkaTemplate;
    private final MeterRegistry meterRegistry;
    private final boolean kafkaEnabled;
    private final String topic;

    public TechnicianEventPublisher(
        KafkaTemplate<String, TechnicianEvent> kafkaTemplate,
        MeterRegistry meterRegistry,
        @Value("${iam.kafka.enabled:true}") boolean kafkaEnabled,
        @Value("${iam.kafka.technician-events-topic:iam.technician.events}") String topic
    ) {
        this.kafkaTemplate = kafkaTemplate;
        this.meterRegistry = meterRegistry;
        this.kafkaEnabled = kafkaEnabled;
        this.topic = topic;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onTechnicianEvent(TechnicianEvent event) {
        if (!kafkaEnabled) {
            return;
        }
        String key = event.payload().id().toString();
        kafkaTemplate.send(topic, key, event).whenComplete((res, ex) -> {
            if (ex != null) {
                meterRegistry.counter("fabrica.kafka.publish.errors", "service", "iam-service").increment();
                log.error("Falha ao publicar evento {} no tópico {}: {}", event.eventType(), topic, ex.getMessage(), ex);
            }
        });
    }
}
