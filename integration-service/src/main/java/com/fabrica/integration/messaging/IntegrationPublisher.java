package com.fabrica.integration.messaging;

import com.fabrica.integration.domain.OutboxEvent;
import com.fabrica.integration.domain.OutboxStatus;
import com.fabrica.integration.repository.OutboxEventRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class IntegrationPublisher {

    private final KafkaTemplate<String, IntegrationEnvelope> kafkaTemplate;
    private final OutboxEventRepository outboxRepository;
    private final OutboxRelayService outboxRelayService;
    private final ObjectMapper objectMapper;
    private final boolean kafkaEnabled;

    public IntegrationPublisher(
        KafkaTemplate<String, IntegrationEnvelope> kafkaTemplate,
        OutboxEventRepository outboxRepository,
        OutboxRelayService outboxRelayService,
        ObjectMapper objectMapper,
        @Value("${integration.kafka.enabled:true}") boolean kafkaEnabled
    ) {
        this.kafkaTemplate = kafkaTemplate;
        this.outboxRepository = outboxRepository;
        this.outboxRelayService = outboxRelayService;
        this.objectMapper = objectMapper;
        this.kafkaEnabled = kafkaEnabled;
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void persistOutboxBeforeCommit(IntegrationMessage message) {
        try {
            OutboxEvent outbox = new OutboxEvent();
            outbox.setId(message.envelope().eventId());
            outbox.setTopic(message.topic().getTopicName());
            outbox.setMessageKey(message.key());
            outbox.setEventType(message.envelope().eventType());
            outbox.setPayloadJson(objectMapper.writeValueAsString(message.envelope()));
            outbox.setStatus(OutboxStatus.PENDING);
            outboxRepository.saveAndFlush(outbox);
        } catch (Exception ex) {
            throw new IllegalStateException("Falha ao persistir evento de integração no Outbox.", ex);
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onIntegrationMessage(IntegrationMessage message) {
        if (!kafkaEnabled) {
            return;
        }
        kafkaTemplate.send(message.topic().getTopicName(), message.key(), message.envelope())
            .whenComplete((result, ex) -> {
                if (ex == null) {
                    outboxRelayService.markPublished(message.envelope().eventId());
                } else {
                    outboxRelayService.markAttemptFailure(message.envelope().eventId(), ex);
                }
            });
    }
}
