package com.fabrica.scheduling.messaging;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class SagaPublisher {

    private final KafkaTemplate<String, SagaEnvelope> kafkaTemplate;
    private final boolean kafkaEnabled;

    public SagaPublisher(
        KafkaTemplate<String, SagaEnvelope> kafkaTemplate,
        @Value("${scheduling.kafka.enabled:true}") boolean kafkaEnabled
    ) {
        this.kafkaTemplate = kafkaTemplate;
        this.kafkaEnabled = kafkaEnabled;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onSagaMessage(SagaMessage message) {
        if (!kafkaEnabled) {
            return;
        }
        kafkaTemplate.send(message.topic().getTopicName(), message.key(), message.envelope());
    }
}
