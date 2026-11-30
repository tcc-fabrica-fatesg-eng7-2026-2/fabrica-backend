package com.fabrica.equipment.messaging;

import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class EquipmentEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(EquipmentEventPublisher.class);

    private final KafkaTemplate<String, EquipmentDomainEvent> kafkaTemplate;
    private final MeterRegistry meterRegistry;
    private final boolean kafkaEnabled;

    public EquipmentEventPublisher(
        KafkaTemplate<String, EquipmentDomainEvent> kafkaTemplate,
        MeterRegistry meterRegistry,
        @Value("${equipment.kafka.enabled:true}") boolean kafkaEnabled
    ) {
        this.kafkaTemplate = kafkaTemplate;
        this.meterRegistry = meterRegistry;
        this.kafkaEnabled = kafkaEnabled;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onEquipmentEvent(EquipmentEventMessage message) {
        if (!kafkaEnabled) {
            return;
        }
        String topicName = message.topic().getTopicName();
        kafkaTemplate.send(topicName, message.key(), message.event()).whenComplete((res, ex) -> {
            if (ex != null) {
                meterRegistry.counter("fabrica.kafka.publish.errors", "service", "equipment-service").increment();
                log.error("Falha ao publicar evento {} no tópico {}: {}", message.event().eventType(), topicName, ex.getMessage(), ex);
            }
        });
    }
}
