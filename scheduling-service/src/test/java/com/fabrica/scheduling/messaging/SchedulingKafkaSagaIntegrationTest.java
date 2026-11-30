package com.fabrica.scheduling.messaging;

import com.fabrica.scheduling.domain.AgendamentoCalibracao;
import com.fabrica.scheduling.domain.CertificadoCalibracao;
import com.fabrica.scheduling.domain.InstrumentoSnapshot;
import com.fabrica.scheduling.domain.StatusAgendamento;
import com.fabrica.scheduling.repository.AgendamentoCalibracaoRepository;
import com.fabrica.scheduling.repository.CertificadoCalibracaoRepository;
import com.fabrica.scheduling.repository.InstrumentoSnapshotRepository;
import com.fabrica.scheduling.support.TestJwtFactory;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:scheduling_saga_db;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
    "spring.kafka.consumer.group-id=scheduling-saga-test",
    "scheduling.kafka.enabled=true",
    "spring.kafka.listener.auto-startup=true",
    "spring.kafka.bootstrap-servers=${spring.embedded.kafka.brokers}"
})
@AutoConfigureMockMvc
@EmbeddedKafka(partitions = 1, topics = {
    "equipment.instrument.events",
    "equipment.department.events",
    "equipment.vendor.events",
    "equipment.parameter.events",
    "iam.technician.events",
    "integration.calibration.events",
    "scheduling.calibration.commands",
    "scheduling.calibration.events"
})
@DirtiesContext
class SchedulingKafkaSagaIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private EmbeddedKafkaBroker embeddedKafkaBroker;

    @Autowired
    private InstrumentoSnapshotRepository instrumentoRepository;

    @Autowired
    private AgendamentoCalibracaoRepository agendamentoRepository;

    @Autowired
    private CertificadoCalibracaoRepository certificadoRepository;

    @Test
    void shouldExecuteFullCqrsSyncAndIdempotentCalibrationSagaEndToEnd() throws Exception {
        Map<String, Object> producerProps = new HashMap<>(KafkaTestUtils.producerProps(embeddedKafkaBroker));
        producerProps.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        producerProps.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        KafkaTemplate<String, String> stringProducer = new KafkaTemplate<>(new DefaultKafkaProducerFactory<>(producerProps));

        Map<String, Object> consumerProps = KafkaTestUtils.consumerProps("saga-verify-group", "true", embeddedKafkaBroker);
        consumerProps.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        Consumer<String, String> consumer = new DefaultKafkaConsumerFactory<>(
            consumerProps, new StringDeserializer(), new StringDeserializer()
        ).createConsumer();
        consumer.subscribe(List.of("scheduling.calibration.commands", "scheduling.calibration.events"));

        try {
            UUID filialId = UUID.randomUUID();
            UUID deptoId = UUID.randomUUID();
            UUID vendorId = UUID.randomUUID();
            UUID instId = UUID.randomUUID();
            UUID techId = UUID.randomUUID();

            // 1. Enviar eventos CQRS simulando equipment-service e iam-service
            stringProducer.send("equipment.vendor.events", vendorId.toString(), objectMapper.writeValueAsString(Map.of(
                "eventId", UUID.randomUUID(),
                "eventType", "VendorCreated",
                "occurredAt", Instant.now().toString(),
                "correlationId", UUID.randomUUID().toString(),
                "schemaVersion", "1.0",
                "payload", Map.of(
                    "id", vendorId, "nome", "SUPORTY", "cnpj", "11222333000181",
                    "codigoExterno", "1213", "ativo", true, "updatedAt", Instant.now().toString()
                )
            ))).get();

            stringProducer.send("iam.technician.events", techId.toString(), objectMapper.writeValueAsString(Map.of(
                "eventId", UUID.randomUUID(),
                "eventType", "TechnicianCreated",
                "occurredAt", Instant.now().toString(),
                "correlationId", UUID.randomUUID().toString(),
                "schemaVersion", "1.0",
                "payload", Map.of(
                    "id", techId, "nome", "José Carlos", "matricula", "INST-01",
                    "email", "jose@fabrica.local", "login", "jose.carlos", "role", "INSTRUMENTADOR",
                    "filialId", filialId.toString(), "ativo", true, "updatedAt", Instant.now().toString()
                )
            ))).get();

            stringProducer.send("equipment.instrument.events", instId.toString(), objectMapper.writeValueAsString(Map.of(
                "eventId", UUID.randomUUID(),
                "eventType", "InstrumentCreated",
                "occurredAt", Instant.now().toString(),
                "correlationId", UUID.randomUUID().toString(),
                "schemaVersion", "1.0",
                "payload", Map.ofEntries(
                    Map.entry("id", instId), Map.entry("filialId", filialId), Map.entry("departamentoId", deptoId),
                    Map.entry("departamentoNome", "LABORATÓRIO"), Map.entry("terceirizadaPadraoId", vendorId),
                    Map.entry("tag", "VISC-0011"), Map.entry("nome", "VISCOSÍMETRO"), Map.entry("localizacao", "LAB"),
                    Map.entry("unidadeMedida", "s"), Map.entry("classificacao", "PCC"), Map.entry("equipamentoCritico", true),
                    Map.entry("frequencia", "ANUAL"), Map.entry("periodicidadeDias", 365),
                    Map.entry("agendamentoAutomatico", true), Map.entry("ativo", true), Map.entry("updatedAt", Instant.now().toString())
                )
            ))).get();

            // Aguardar snapshot sincronizado
            waitUntil(() -> instrumentoRepository.findById(instId).isPresent(), 8000L);
            InstrumentoSnapshot snap = instrumentoRepository.findById(instId).orElseThrow();
            snap.setUltimoNumeroCertificado("2025-00001");
            instrumentoRepository.saveAndFlush(snap);

            // 2. Criar agendamento enviando imediatamente -> dispara BookExternalCalibrationCommand
            String token = TestJwtFactory.instrumentador(techId, filialId);
            MvcResult created = mockMvc.perform(post("/api/v1/agendamentos")
                    .header("Authorization", "Bearer " + token)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(Map.of(
                        "instrumentoId", instId.toString(),
                        "dataPrevista", LocalDate.now().toString(),
                        "enviarImediatamente", true
                    ))))
                .andExpect(status().isCreated())
                .andReturn();

            UUID agendamentoId = UUID.fromString(objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asText());

            JsonNode cmdEvent = pollForEvent(consumer, "scheduling.calibration.commands", "BookExternalCalibrationCommand", 8000L);
            assertNotNull(cmdEvent, "BookExternalCalibrationCommand deve ser publicado");
            assertEquals(agendamentoId.toString(), cmdEvent.get("payload").get("agendamentoId").asText());

            // 3. Simular BookingSucceeded
            stringProducer.send("integration.calibration.events", agendamentoId.toString(), objectMapper.writeValueAsString(Map.of(
                "eventId", UUID.randomUUID(),
                "eventType", "BookingSucceeded",
                "occurredAt", Instant.now().toString(),
                "correlationId", UUID.randomUUID().toString(),
                "schemaVersion", "1.0",
                "payload", Map.of(
                    "agendamentoId", agendamentoId, "filialId", filialId, "instrumentoId", instId,
                    "externalCalibrationId", "114566", "externalEquipmentId", "55899"
                )
            ))).get();

            waitUntil(() -> agendamentoRepository.findById(agendamentoId)
                .map(a -> a.getStatus() == StatusAgendamento.AGENDADO_TERCEIRIZADA).orElse(false), 8000L);

            // 4. Simular CertificateCollected entregue DUAS vezes (idempotência!)
            UUID certEventId = UUID.randomUUID();
            LocalDate calDate = LocalDate.of(2026, 10, 20);
            String certJson = objectMapper.writeValueAsString(Map.of(
                "eventId", certEventId,
                "eventType", "CertificateCollected",
                "occurredAt", Instant.now().toString(),
                "correlationId", UUID.randomUUID().toString(),
                "schemaVersion", "1.0",
                "payload", Map.of(
                    "agendamentoId", agendamentoId, "filialId", filialId, "instrumentoId", instId,
                    "numeroCertificado", "2026-09994", "dataCalibracao", calDate.toString(),
                    "dataEmissaoCertificado", calDate.toString(), "conformidadeExterna", "sem_especificacao",
                    "urlPdfExterno", "http://localhost:8000/api/v1/calibracoes/114566/certificado"
                )
            ));
            stringProducer.send("integration.calibration.events", agendamentoId.toString(), certJson).get();
            stringProducer.send("integration.calibration.events", agendamentoId.toString(), certJson).get();

            waitUntil(() -> agendamentoRepository.findById(agendamentoId)
                .map(a -> a.getStatus() == StatusAgendamento.AGUARDANDO_VALIDACAO).orElse(false), 8000L);

            assertEquals(1, certificadoRepository.count(), "Idempotência deve garantir apenas 1 certificado");
            CertificadoCalibracao cert = certificadoRepository.findAll().get(0);
            assertEquals("2026-09994", cert.getNumeroCertificado());
            assertEquals("2025-00001", cert.getNumeroCertificadoAnterior());

            InstrumentoSnapshot snapBeforeApproval = instrumentoRepository.findById(instId).orElseThrow();
            assertNull(snapBeforeApproval.getDataProximaCalibracao(), "Data próxima calibração só avança após validação APROVADO");

            // 5. Validar certificado -> avança dataProximaCalibracao e publica CalibrationConcluded
            mockMvc.perform(post("/api/v1/certificados/" + cert.getId() + "/validar")
                    .header("Authorization", "Bearer " + token)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(Map.of(
                        "statusValidacao", "APROVADO",
                        "erroMaximoEncontrado", 0.05,
                        "requerCorrecao", false
                    ))))
                .andExpect(status().isOk());

            InstrumentoSnapshot updatedSnap = instrumentoRepository.findById(instId).orElseThrow();
            assertEquals(calDate.plusDays(365), updatedSnap.getDataProximaCalibracao());

            JsonNode concluded = pollForEvent(consumer, "scheduling.calibration.events", "CalibrationConcluded", 8000L);
            assertNotNull(concluded, "CalibrationConcluded deve ser publicado");
            assertEquals("2026-09994", concluded.get("payload").get("numeroCertificado").asText());
            assertEquals("APROVADO", concluded.get("payload").get("statusValidacao").asText());
            assertEquals("José Carlos", concluded.get("payload").get("validadoPorNome").asText());
        } finally {
            consumer.close();
        }
    }

    private void waitUntil(java.util.function.BooleanSupplier condition, long timeoutMs) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (condition.getAsBoolean()) {
                return;
            }
            Thread.sleep(150);
        }
        assertTrue(condition.getAsBoolean(), "Condição assíncrona não satisfeita dentro do timeout");
    }

    private JsonNode pollForEvent(Consumer<String, String> consumer, String topic, String expectedType, long timeoutMs) throws Exception {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            ConsumerRecords<String, String> batch = consumer.poll(Duration.ofMillis(250));
            for (ConsumerRecord<String, String> rec : batch) {
                if (topic.equals(rec.topic())) {
                    JsonNode node = objectMapper.readTree(rec.value());
                    if (expectedType.equals(node.get("eventType").asText())) {
                        return node;
                    }
                }
            }
        }
        return null;
    }
}
