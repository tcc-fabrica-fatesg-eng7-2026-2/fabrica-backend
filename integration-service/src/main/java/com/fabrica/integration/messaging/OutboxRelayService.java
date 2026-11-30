package com.fabrica.integration.messaging;

import com.fabrica.integration.domain.OutboxEvent;
import com.fabrica.integration.domain.OutboxStatus;
import com.fabrica.integration.repository.OutboxEventRepository;
import io.micrometer.core.instrument.MeterRegistry;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class OutboxRelayService {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelayService.class);
    private static final int MAX_ATTEMPTS = 10;

    private final OutboxEventRepository outboxRepository;
    private final KafkaTemplate<String, String> stringKafkaTemplate;
    private final MeterRegistry meterRegistry;
    private final TransactionTemplate requiresNewTx;
    private final boolean kafkaEnabled;

    public OutboxRelayService(
        OutboxEventRepository outboxRepository,
        @Qualifier("stringKafkaTemplate") KafkaTemplate<String, String> stringKafkaTemplate,
        MeterRegistry meterRegistry,
        PlatformTransactionManager transactionManager,
        @Value("${integration.kafka.enabled:true}") boolean kafkaEnabled
    ) {
        this.outboxRepository = outboxRepository;
        this.stringKafkaTemplate = stringKafkaTemplate;
        this.meterRegistry = meterRegistry;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.kafkaEnabled = kafkaEnabled;
    }

    @Scheduled(fixedDelayString = "${integration.outbox.relay-delay-ms:15000}")
    @SchedulerLock(name = "integration_outbox_relay", lockAtMostFor = "PT2M", lockAtLeastFor = "PT5S")
    public void relayPendingEvents() {
        if (!kafkaEnabled) {
            return;
        }
        List<OutboxEvent> pending = outboxRepository.findTop50ByStatusOrderByCreatedAtAsc(OutboxStatus.PENDING);
        for (OutboxEvent event : pending) {
            try {
                stringKafkaTemplate.send(event.getTopic(), event.getMessageKey(), event.getPayloadJson()).get();
                markPublished(event.getId());
            } catch (Exception ex) {
                markAttemptFailure(event.getId(), ex);
            }
        }
    }

    public void markPublished(UUID id) {
        requiresNewTx.executeWithoutResult(status -> outboxRepository.findById(id).ifPresent(ev -> {
            ev.setStatus(OutboxStatus.PUBLISHED);
            ev.setPublishedAt(Instant.now());
            ev.setAttempts(ev.getAttempts() + 1);
            ev.setLastError(null);
            outboxRepository.saveAndFlush(ev);
        }));
    }

    public void markAttemptFailure(UUID id, Throwable ex) {
        String errMsg = ex != null && ex.getMessage() != null ? ex.getMessage() : "Erro de envio ao Kafka";
        if (errMsg.length() > 480) {
            errMsg = errMsg.substring(0, 480);
        }
        String finalMsg = errMsg;
        requiresNewTx.executeWithoutResult(status -> outboxRepository.findById(id).ifPresent(ev -> {
            int nextAttempts = ev.getAttempts() + 1;
            ev.setAttempts(nextAttempts);
            ev.setLastError(finalMsg);
            if (nextAttempts >= MAX_ATTEMPTS) {
                ev.setStatus(OutboxStatus.FAILED);
            }
            outboxRepository.saveAndFlush(ev);
        }));
        meterRegistry.counter("fabrica.kafka.publish.errors", "service", "integration-service").increment();
        log.error("Falha ao publicar evento Outbox {} no Kafka: {}", id, finalMsg, ex);
    }
}
