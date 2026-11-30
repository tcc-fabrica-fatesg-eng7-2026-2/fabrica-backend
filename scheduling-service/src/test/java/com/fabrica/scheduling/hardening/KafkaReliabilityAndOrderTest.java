package com.fabrica.scheduling.hardening;

import com.fabrica.scheduling.domain.InstrumentoSnapshot;
import com.fabrica.scheduling.dto.CreateAgendamentoRequest;
import com.fabrica.scheduling.repository.AgendamentoCalibracaoRepository;
import com.fabrica.scheduling.repository.EventoProcessadoRepository;
import com.fabrica.scheduling.repository.InstrumentoSnapshotRepository;
import com.fabrica.scheduling.security.AuthenticatedActor;
import com.fabrica.scheduling.service.AgendamentoService;
import com.fabrica.scheduling.service.SnapshotSyncService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@DirtiesContext
@EmbeddedKafka(
    partitions = 1,
    topics = {
        "equipment.instrument.events",
        "equipment.instrument.events.DLT",
        "scheduling.calibration.commands"
    }
)
@TestPropertySource(properties = {
    "spring.datasource.url=jdbc:h2:mem:scheduling_reliability_db;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
    "scheduling.kafka.enabled=false",
    "spring.kafka.listener.auto-startup=true",
    "scheduling.kafka.error-handler.backoff-ms=50",
    "scheduling.kafka.error-handler.max-retries=1"
})
class KafkaReliabilityAndOrderTest {

    @Autowired
    private SnapshotSyncService snapshotSyncService;

    @Autowired
    private InstrumentoSnapshotRepository instrumentoRepository;

    @Autowired
    private AgendamentoCalibracaoRepository agendamentoRepository;

    @Autowired
    private EventoProcessadoRepository eventoProcessadoRepository;

    @Autowired
    private AgendamentoService agendamentoService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private EmbeddedKafkaBroker embeddedKafkaBroker;

    @BeforeEach
    void setUp() {
        agendamentoRepository.deleteAll();
        instrumentoRepository.deleteAll();
        eventoProcessadoRepository.deleteAll();
    }

    @Test
    void ignoresOutOfOrderOlderCqrsUpdatePreservingNewerSnapshot() {
        UUID instId = UUID.randomUUID();
        UUID filialId = UUID.randomUUID();
        UUID deptoId = UUID.randomUUID();
        Instant tNew = Instant.parse("2026-11-30T12:00:00Z");
        Instant tOld = Instant.parse("2026-11-30T10:00:00Z");

        snapshotSyncService.handleInstrumentEvent(
            UUID.randomUUID(), "InstrumentUpdated",
            objectMapper.valueToTree(instrumentPayload(instId, filialId, deptoId, "TAG-NEW", "Nome Mais Novo", tNew))
        );
        snapshotSyncService.handleInstrumentEvent(
            UUID.randomUUID(), "InstrumentUpdated",
            objectMapper.valueToTree(instrumentPayload(instId, filialId, deptoId, "TAG-OLD", "Nome Atrasado", tOld))
        );

        InstrumentoSnapshot snap = instrumentoRepository.findById(instId).orElseThrow();
        assertThat(snap.getTag()).isEqualTo("TAG-NEW");
        assertThat(snap.getNome()).isEqualTo("Nome Mais Novo");
    }

    @Test
    void recordsOutboxEventAtomicallyWhenDispatchingCalibrationBooking() {
        UUID filialId = UUID.randomUUID();
        UUID vendorId = UUID.randomUUID();
        UUID instId = UUID.randomUUID();

        InstrumentoSnapshot s = new InstrumentoSnapshot();
        s.setId(instId);
        s.setFilialId(filialId);
        s.setDepartamentoId(UUID.randomUUID());
        s.setTerceirizadaPadraoId(vendorId);
        s.setTag("OUTBOX-01");
        s.setNome("Manômetro Outbox");
        s.setPeriodicidadeDias(180);
        s.setAtivo(true);
        s.setUpdatedAt(Instant.now());
        instrumentoRepository.saveAndFlush(s);

        AuthenticatedActor admin = new AuthenticatedActor(UUID.randomUUID().toString(), "admin", "ADMINISTRADOR", "-1");
        agendamentoService.create(new CreateAgendamentoRequest(instId, vendorId, LocalDate.now().plusDays(3), true, "obs"), admin);

        Integer outboxCount = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM outbox_events WHERE event_type = 'BookExternalCalibrationCommand'",
            Integer.class
        );
        assertThat(outboxCount).isNotNull().isGreaterThanOrEqualTo(1);
    }

    @Test
    void routesPoisonPillMessageToDeadLetterTopicViaDefaultErrorHandler() throws Exception {
        Map<String, Object> prodProps = KafkaTestUtils.producerProps(embeddedKafkaBroker);
        prodProps.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        prodProps.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        DefaultKafkaProducerFactory<String, String> producerFactory = new DefaultKafkaProducerFactory<>(prodProps);
        KafkaTemplate<String, String> producer = new KafkaTemplate<>(producerFactory);

        Map<String, Object> consProps = KafkaTestUtils.consumerProps("dlt-test-" + UUID.randomUUID(), "true", embeddedKafkaBroker);
        consProps.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        try (Consumer<String, String> dltConsumer = new DefaultKafkaConsumerFactory<>(
            consProps, new StringDeserializer(), new StringDeserializer()
        ).createConsumer()) {
            embeddedKafkaBroker.consumeFromAnEmbeddedTopic(dltConsumer, "equipment.instrument.events.DLT");

            producer.send("equipment.instrument.events", "bad-key", "{invalid-json-poison-pill").get();

            ConsumerRecord<String, String> received = null;
            long deadline = System.currentTimeMillis() + 8000L;
            while (System.currentTimeMillis() < deadline && received == null) {
                for (ConsumerRecord<String, String> r : dltConsumer.poll(Duration.ofMillis(200))) {
                    if ("{invalid-json-poison-pill".equals(r.value())) {
                        received = r;
                        break;
                    }
                }
            }
            assertThat(received).as("Poison pill deve ser encaminhada para equipment.instrument.events.DLT").isNotNull();
        } finally {
            producerFactory.destroy();
        }
    }

    private Map<String, Object> instrumentPayload(UUID id, UUID filial, UUID depto, String tag, String nome, Instant updatedAt) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("filialId", filial);
        m.put("departamentoId", depto);
        m.put("departamentoNome", "UTILIDADES");
        m.put("tag", tag);
        m.put("nome", nome);
        m.put("ativo", true);
        m.put("updatedAt", updatedAt.toString());
        return m;
    }
}
