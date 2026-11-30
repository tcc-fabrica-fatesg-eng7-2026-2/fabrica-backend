package com.fabrica.iam.messaging;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class TechnicianEventPublisher {

    private final KafkaTemplate<String, TechnicianEvent> kafkaTemplate;
    private final boolean kafkaEnabled;
    private final String topic;

    public TechnicianEventPublisher(
        KafkaTemplate<String, TechnicianEvent> kafkaTemplate,
        @Value("${iam.kafka.enabled:true}") boolean kafkaEnabled,
        @Value("${iam.kafka.technician-events-topic:iam.technician.events}") String topic
    ) {
        this.kafkaTemplate = kafkaTemplate;
        this.kafkaEnabled = kafkaEnabled;
        this.topic = topic;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onTechnicianEvent(TechnicianEvent event) {
        if (!kafkaEnabled) {
            return;
        }
        String key = event.payload().id().toString();
        kafkaTemplate.send(topic, key, event);
    }
}
