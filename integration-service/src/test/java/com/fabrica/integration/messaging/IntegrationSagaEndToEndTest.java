package com.fabrica.integration.messaging;

import com.fabrica.integration.client.MetrikaApiClient;
import com.fabrica.integration.config.MetrikaProperties;
import com.fabrica.integration.domain.IntegracaoCalibracao;
import com.fabrica.integration.domain.LogIntegracao;
import com.fabrica.integration.domain.StatusIntegracao;
import com.fabrica.integration.domain.TipoOperacaoIntegracao;
import com.fabrica.integration.repository.EventoProcessadoRepository;
import com.fabrica.integration.repository.IntegracaoCalibracaoRepository;
import com.fabrica.integration.repository.LogIntegracaoRepository;
import com.fabrica.integration.repository.MapeamentoEquipamentoExternoRepository;
import com.fabrica.integration.support.FakeMetrikaServer;
import com.fabrica.integration.support.TestJwtFactory;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext
@EmbeddedKafka(
    partitions = 1,
    topics = {
        "scheduling.calibration.commands",
        "scheduling.calibration.events",
        "integration.calibration.events",
        "integration.calibration.dlq"
    }
)
@TestPropertySource(properties = {
    "integration.kafka.enabled=true",
    "spring.kafka.listener.auto-startup=true"
})
class IntegrationSagaEndToEndTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private EmbeddedKafkaBroker embeddedKafkaBroker;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private IntegracaoCalibracaoRepository integracaoRepository;

    @Autowired
    private MapeamentoEquipamentoExternoRepository mapeamentoRepository;

    @Autowired
    private LogIntegracaoRepository logRepository;

    @Autowired
    private EventoProcessadoRepository eventoProcessadoRepository;

    @Autowired
    private MetrikaProperties metrikaProperties;

    @Autowired
    private MetrikaApiClient metrikaApiClient;

    private FakeMetrikaServer server;
    private KafkaTemplate<String, String> rawProducer;
    private Consumer<String, String> eventsConsumer;
    private Consumer<String, String> dlqConsumer;

    @BeforeEach
    void setUp() throws IOException {
        integracaoRepository.deleteAll();
        mapeamentoRepository.deleteAll();
        logRepository.deleteAll();
        eventoProcessadoRepository.deleteAll();

        server = new FakeMetrikaServer();
        metrikaProperties.setBaseUrl(server.baseUrl());
        metrikaApiClient.clearCachedToken();

        Map<String, Object> prodProps = KafkaTestUtils.producerProps(embeddedKafkaBroker);
        prodProps.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        prodProps.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        rawProducer = new KafkaTemplate<>(new DefaultKafkaProducerFactory<>(prodProps));

        eventsConsumer = createConsumer("test-integration-events-" + UUID.randomUUID(), "integration.calibration.events");
        dlqConsumer = createConsumer("test-integration-dlq-" + UUID.randomUUID(), "integration.calibration.dlq");
    }

    @AfterEach
    void tearDown() {
        if (eventsConsumer != null) {
            eventsConsumer.close();
        }
        if (dlqConsumer != null) {
            dlqConsumer.close();
        }
        server.close();
    }

    @Test
    void fullSagaFlowBookingIdempotencyFailureDlqRetryPollingIsolationAndErpAudit() throws Exception {
        UUID filialId = UUID.randomUUID();
        UUID instrumentoId = UUID.randomUUID();
        UUID agendamentoOk = UUID.randomUUID();

        // 1. BookExternalCalibrationCommand (novo equipamento) -> BookingSucceeded
        UUID cmdEventId = UUID.randomUUID();
        String cmdJson = envelopeJson(cmdEventId, "BookExternalCalibrationCommand", bookingPayload(
            agendamentoOk, filialId, instrumentoId, "PT-SAGA-01"
        ));
        rawProducer.send("scheduling.calibration.commands", agendamentoOk.toString(), cmdJson).get();

        JsonNode succeeded = pollEventByType(eventsConsumer, "BookingSucceeded", agendamentoOk);
        assertThat(succeeded.path("payload").path("externalCalibrationId").asText()).isNotBlank();
        assertThat(succeeded.path("payload").path("externalEquipmentId").asText()).isNotBlank();
        int extCalIdOk = Integer.parseInt(succeeded.path("payload").path("externalCalibrationId").asText());
        int bookingCountAfterFirst = server.getBookingPostCount();

        // Reentrega duplicada (mesmo agendamentoId, outro eventId) -> idempotente (NAO abre 2a calibracao)
        String dupCmdJson = envelopeJson(UUID.randomUUID(), "BookExternalCalibrationCommand", bookingPayload(
            agendamentoOk, filialId, instrumentoId, "PT-SAGA-01"
        ));
        rawProducer.send("scheduling.calibration.commands", agendamentoOk.toString(), dupCmdJson).get();
        Thread.sleep(300);
        assertThat(server.getBookingPostCount()).isEqualTo(bookingCountAfterFirst);

        // 2. Falha externa definitiva -> FALHA_ENVIO + BookingFailed + BookingDeadLetter (DLQ) + reenvio com sucesso
        UUID agendamentoFalha = UUID.randomUUID();
        UUID instrumentoFalha = UUID.randomUUID();
        server.setForceBookingUnavailable(true);

        rawProducer.send("scheduling.calibration.commands", agendamentoFalha.toString(),
            envelopeJson(UUID.randomUUID(), "BookExternalCalibrationCommand", bookingPayload(
                agendamentoFalha, filialId, instrumentoFalha, "PT-FAIL-02"
            ))).get();

        JsonNode failed = pollEventByType(eventsConsumer, "BookingFailed", agendamentoFalha);
        assertThat(failed.path("payload").path("motivoFalha").asText()).isNotBlank();
        assertThat(failed.path("payload").path("motivoFalha").asText()).doesNotContain("calibre123");

        JsonNode dlq = pollEventByType(dlqConsumer, "BookingDeadLetter", agendamentoFalha);
        assertThat(dlq.path("payload").path("agendamentoId").asText()).isEqualTo(agendamentoFalha.toString());

        IntegracaoCalibracao failedRecord = integracaoRepository.findByAgendamentoId(agendamentoFalha).orElseThrow();
        assertThat(failedRecord.getStatus()).isEqualTo(StatusIntegracao.FALHA_ENVIO);
        assertThat(failedRecord.getTentativas()).isEqualTo(1);

        // Recupera Metrika e reenvia comando -> incrementa tentativas para 2 e publica BookingSucceeded
        server.setForceBookingUnavailable(false);
        rawProducer.send("scheduling.calibration.commands", agendamentoFalha.toString(),
            envelopeJson(UUID.randomUUID(), "BookExternalCalibrationCommand", bookingPayload(
                agendamentoFalha, filialId, instrumentoFalha, "PT-FAIL-02"
            ))).get();

        JsonNode retriedOk = pollEventByType(eventsConsumer, "BookingSucceeded", agendamentoFalha);
        int extCalIdRetried = Integer.parseInt(retriedOk.path("payload").path("externalCalibrationId").asText());
        IntegracaoCalibracao retriedRecord = integracaoRepository.findByAgendamentoId(agendamentoFalha).orElseThrow();
        assertThat(retriedRecord.getStatus()).isEqualTo(StatusIntegracao.AGENDADA);
        assertThat(retriedRecord.getTentativas()).isEqualTo(2);

        // 3. Polling em lote com isolamento de falhas:
        //    - agendamentoOk: finalizada com certificado valido -> CertificateCollected
        //    - agendamentoFalha (retried): erro isolado 503 na leitura -> POLLING_ERROR sem abortar o lote
        //    - agendamentoSemCert: situacao=99 sem numero de certificado -> permanece AGENDADA
        //    - agendamentoPendente: situacao=10 -> permanece AGENDADA
        server.finishCalibration(extCalIdOk, "CERT-SAGA-2026-01", "2026-11-29", "2026-11-30", "CONFORME");
        server.setCalibrationReadFailure(extCalIdRetried, true);

        int eqSemCert = server.seedEquipment("PT-NOCERT-03");
        int calSemCert = server.seedCalibration(eqSemCert, 99, null, "2026-11-29", null, null);
        seedAgendada(UUID.randomUUID(), filialId, "PT-NOCERT-03", String.valueOf(eqSemCert), String.valueOf(calSemCert));

        int eqPend = server.seedEquipment("PT-PEND-04");
        int calPend = server.seedCalibration(eqPend, 10, null, "2026-11-29", null, null);
        seedAgendada(UUID.randomUUID(), filialId, "PT-PEND-04", String.valueOf(eqPend), String.valueOf(calPend));

        mockMvc.perform(post("/api/v1/integracoes/sincronizar")
                .header("Authorization", "Bearer " + TestJwtFactory.globalAdmin()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.consultadas").value(4))
            .andExpect(jsonPath("$.certificadosColetados").value(1))
            .andExpect(jsonPath("$.aindaPendentes").value(2))
            .andExpect(jsonPath("$.erros").value(1));

        JsonNode collected = pollEventByType(eventsConsumer, "CertificateCollected", agendamentoOk);
        assertThat(collected.path("payload").path("numeroCertificado").asText()).isEqualTo("CERT-SAGA-2026-01");
        assertThat(collected.path("payload").path("urlPdfExterno").asText()).contains("/calibracoes/" + extCalIdOk + "/certificado");

        IntegracaoCalibracao collectedRecord = integracaoRepository.findByAgendamentoId(agendamentoOk).orElseThrow();
        assertThat(collectedRecord.getStatus()).isEqualTo(StatusIntegracao.CERTIFICADO_COLETADO);
        assertThat(collectedRecord.getNumeroCertificadoColetado()).isEqualTo("CERT-SAGA-2026-01");

        // Novo ciclo de polling nao reemite CertificateCollected para o ja coletado
        mockMvc.perform(post("/api/v1/integracoes/sincronizar")
                .header("Authorization", "Bearer " + TestJwtFactory.globalAdmin()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.consultadas").value(3))
            .andExpect(jsonPath("$.certificadosColetados").value(0));

        // 4. Consumo idempotente de CalibrationConcluded -> 1 unico LogIntegracao(ERP_EXPORT_AUDIT)
        UUID concludedEventId = UUID.randomUUID();
        Map<String, Object> concludedPayload = new LinkedHashMap<>();
        concludedPayload.put("agendamentoId", agendamentoOk);
        concludedPayload.put("filialId", filialId);
        concludedPayload.put("instrumentoId", instrumentoId);
        concludedPayload.put("instrumentoTag", "PT-SAGA-01");
        concludedPayload.put("certificadoId", UUID.randomUUID());
        concludedPayload.put("numeroCertificado", "CERT-SAGA-2026-01");
        concludedPayload.put("statusValidacao", "APROVADO");
        concludedPayload.put("validadoPorNome", "Carlos Silva");

        String concludedJson = envelopeJson(concludedEventId, "CalibrationConcluded", concludedPayload);
        rawProducer.send("scheduling.calibration.events", agendamentoOk.toString(), concludedJson).get();
        rawProducer.send("scheduling.calibration.events", agendamentoOk.toString(), concludedJson).get();

        awaitErpAuditLog(agendamentoOk);
        Thread.sleep(250);
        List<LogIntegracao> erpLogs = logRepository.findAll().stream()
            .filter(l -> l.getTipoOperacao() == TipoOperacaoIntegracao.ERP_EXPORT_AUDIT
                && agendamentoOk.equals(l.getAgendamentoId()))
            .toList();
        assertThat(erpLogs).hasSize(1);
        assertThat(erpLogs.get(0).isSucesso()).isTrue();
        assertThat(erpLogs.get(0).getMensagem()).contains("CERT-SAGA-2026-01").contains("PENDENTE_ERP_V2");
    }

    private void seedAgendada(UUID agendamentoId, UUID filialId, String tag, String extEqId, String extCalId) {
        IntegracaoCalibracao i = new IntegracaoCalibracao();
        i.setAgendamentoId(agendamentoId);
        i.setFilialId(filialId);
        i.setInstrumentoId(UUID.randomUUID());
        i.setInstrumentoTag(tag);
        i.setExternalEquipmentId(extEqId);
        i.setExternalCalibrationId(extCalId);
        i.setStatus(StatusIntegracao.AGENDADA);
        i.setTentativas(1);
        integracaoRepository.saveAndFlush(i);
    }

    private Map<String, Object> bookingPayload(UUID agendamentoId, UUID filialId, UUID instrumentoId, String tag) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("agendamentoId", agendamentoId);
        p.put("filialId", filialId);
        p.put("instrumentoId", instrumentoId);
        p.put("instrumentoTag", tag);
        p.put("instrumentoNome", "Transmissor de Pressão");
        p.put("localizacao", "UTILIDADES");
        p.put("periodicidadeDias", 180);
        p.put("terceirizadaId", UUID.randomUUID());
        p.put("terceirizadaCodigoExterno", "1213");
        p.put("dataPrevista", "2026-12-10");
        return p;
    }

    private String envelopeJson(UUID eventId, String eventType, Map<String, Object> payload) throws Exception {
        Map<String, Object> env = new LinkedHashMap<>();
        env.put("eventId", eventId);
        env.put("eventType", eventType);
        env.put("occurredAt", Instant.now().toString());
        env.put("correlationId", UUID.randomUUID().toString());
        env.put("schemaVersion", "1.0");
        env.put("payload", payload);
        return objectMapper.writeValueAsString(env);
    }

    private Consumer<String, String> createConsumer(String groupId, String topic) {
        Map<String, Object> props = KafkaTestUtils.consumerProps(groupId, "true", embeddedKafkaBroker);
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        Consumer<String, String> consumer = new DefaultKafkaConsumerFactory<>(
            props, new StringDeserializer(), new StringDeserializer()
        ).createConsumer();
        embeddedKafkaBroker.consumeFromAnEmbeddedTopic(consumer, topic);
        return consumer;
    }

    private JsonNode pollEventByType(Consumer<String, String> consumer, String expectedType, UUID expectedAgendamentoId)
        throws Exception {
        long deadline = System.currentTimeMillis() + 10000L;
        List<String> seen = new ArrayList<>();
        while (System.currentTimeMillis() < deadline) {
            for (ConsumerRecord<String, String> rec : consumer.poll(Duration.ofMillis(250))) {
                JsonNode node = objectMapper.readTree(rec.value());
                String type = node.path("eventType").asText();
                String agId = node.path("payload").path("agendamentoId").asText();
                seen.add(type + ":" + agId);
                if (expectedType.equals(type) && expectedAgendamentoId.toString().equals(agId)) {
                    return node;
                }
            }
        }
        throw new AssertionError("Timeout aguardando " + expectedType + " para " + expectedAgendamentoId + ". Vistos: " + seen);
    }

    private void awaitErpAuditLog(UUID agendamentoId) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 8000L;
        while (System.currentTimeMillis() < deadline) {
            boolean found = logRepository.findAll().stream()
                .anyMatch(l -> l.getTipoOperacao() == TipoOperacaoIntegracao.ERP_EXPORT_AUDIT
                    && agendamentoId.equals(l.getAgendamentoId()));
            if (found) {
                return;
            }
            Thread.sleep(150);
        }
        throw new AssertionError("Timeout aguardando LogIntegracao(ERP_EXPORT_AUDIT) para " + agendamentoId);
    }
}
