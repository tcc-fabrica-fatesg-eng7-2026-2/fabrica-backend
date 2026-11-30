package com.fabrica.equipment.messaging;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class EquipmentEventPublisher {

    private final KafkaTemplate<String, EquipmentDomainEvent> kafkaTemplate;
    private final boolean kafkaEnabled;

    public EquipmentEventPublisher(
        KafkaTemplate<String, EquipmentDomainEvent> kafkaTemplate,
        @Value("${equipment.kafka.enabled:true}") boolean kafkaEnabled
    ) {
        this.kafkaTemplate = kafkaTemplate;
        this.kafkaEnabled = kafkaEnabled;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onEquipmentEvent(EquipmentEventMessage message) {
        if (!kafkaEnabled) {
            return;
        }
        kafkaTemplate.send(message.topic().getTopicName(), message.key(), message.event());
    }
}
