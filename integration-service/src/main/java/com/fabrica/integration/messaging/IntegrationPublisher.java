package com.fabrica.integration.messaging;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class IntegrationPublisher {

    private final KafkaTemplate<String, IntegrationEnvelope> kafkaTemplate;
    private final boolean kafkaEnabled;

    public IntegrationPublisher(
        KafkaTemplate<String, IntegrationEnvelope> kafkaTemplate,
        @Value("${integration.kafka.enabled:true}") boolean kafkaEnabled
    ) {
        this.kafkaTemplate = kafkaTemplate;
        this.kafkaEnabled = kafkaEnabled;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onIntegrationMessage(IntegrationMessage message) {
        if (!kafkaEnabled) {
            return;
        }
        kafkaTemplate.send(message.topic().getTopicName(), message.key(), message.envelope());
    }
}
