package com.fabrica.notification;

import com.fabrica.notification.domain.CanalNotificacao;
import com.fabrica.notification.domain.CanalTipo;
import com.fabrica.notification.domain.Notificacao;
import com.fabrica.notification.domain.StatusNotificacao;
import com.fabrica.notification.domain.TipoCanalConfig;
import com.fabrica.notification.repository.CanalNotificacaoRepository;
import com.fabrica.notification.repository.DestinatarioSnapshotRepository;
import com.fabrica.notification.repository.EventoProcessadoRepository;
import com.fabrica.notification.repository.NotificacaoRepository;
import com.fabrica.notification.service.DestinatarioSyncService;
import com.fabrica.notification.service.NotificationDispatchService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import io.micrometer.core.instrument.MeterRegistry;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext
@EmbeddedKafka(
    partitions = 1,
    topics = {
        "iam.technician.events",
        "scheduling.calibration.events",
        "scheduling.calibration.events.DLT",
        "integration.calibration.events"
    }
)
@TestPropertySource(properties = {
    "spring.kafka.listener.auto-startup=true",
    "spring.kafka.bootstrap-servers=${spring.embedded.kafka.brokers}"
})
class NotificationServiceEndToEndTest {

    private static final String TEST_SECRET = "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970";
    private static HttpServer webhookServer;
    private static final List<String> receivedWebhooks = Collections.synchronizedList(new ArrayList<>());
    private static final AtomicReference<String> lastWebhookSecret = new AtomicReference<>(null);
    private static final AtomicInteger webhookStatus = new AtomicInteger(200);

    @BeforeAll
    static void startWebhookServer() throws IOException {
        webhookServer = HttpServer.create(new InetSocketAddress(0), 0);
        webhookServer.createContext("/hook", exchange -> {
            byte[] body = exchange.getRequestBody().readAllBytes();
            receivedWebhooks.add(new String(body, StandardCharsets.UTF_8));
            lastWebhookSecret.set(exchange.getRequestHeaders().getFirst("X-Webhook-Secret"));
            int st = webhookStatus.get();
            exchange.sendResponseHeaders(st, -1);
            exchange.close();
        });
        webhookServer.start();
    }

    @AfterAll
    static void stopWebhookServer() {
        if (webhookServer != null) {
            webhookServer.stop(0);
        }
    }

    @MockBean
    private JavaMailSender mailSender;

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private EmbeddedKafkaBroker embeddedKafkaBroker;
    @Autowired private DestinatarioSyncService destinatarioSyncService;
    @Autowired private NotificationDispatchService dispatchService;
    @Autowired private DestinatarioSnapshotRepository destinatarioRepository;
    @Autowired private CanalNotificacaoRepository canalRepository;
    @Autowired private NotificacaoRepository notificacaoRepository;
    @Autowired private EventoProcessadoRepository eventoProcessadoRepository;
    @Autowired private MeterRegistry meterRegistry;

    @BeforeEach
    void setUp() {
        reset(mailSender);
        doNothing().when(mailSender).send(any(SimpleMailMessage.class));
        receivedWebhooks.clear();
        lastWebhookSecret.set(null);
        webhookStatus.set(200);
        notificacaoRepository.deleteAll();
        canalRepository.deleteAll();
        destinatarioRepository.deleteAll();
        eventoProcessadoRepository.deleteAll();
    }

    @Test
    void dispatchesEmailAndWebhookIdempotentlyAndSupportsFailureResendAndRbac() throws Exception {
        UUID filial1 = UUID.randomUUID();
        UUID filial2 = UUID.randomUUID();
        UUID techId = UUID.randomUUID();
        String adminF1 = jwt("admin.f1", "ADMINISTRADOR", filial1.toString());
        String tecF1 = jwt("tec.f1", "INSTRUMENTADOR", filial1.toString());
        String tecF2 = jwt("tec.f2", "INSTRUMENTADOR", filial2.toString());

        // 1) Sincronizar destinatário via evento iam.technician.events
        destinatarioSyncService.handleTechnicianEvent(
            UUID.randomUUID(), "TechnicianCreated",
            objectMapper.valueToTree(Map.of(
                "id", techId.toString(),
                "nome", "José Carlos",
                "email", "jose@fabrica.local",
                "role", "INSTRUMENTADOR",
                "filialId", filial1.toString(),
                "ativo", true,
                "updatedAt", Instant.now().toString()
            ))
        );

        // 2) Cadastrar canal Webhook via REST (ADMINISTRADOR permitido; INSTRUMENTADOR -> 403)
        String hookUrl = "http://127.0.0.1:" + webhookServer.getAddress().getPort() + "/hook?token=super-secret-query";
        Map<String, Object> canalBody = Map.of(
            "filialId", filial1.toString(),
            "tipo", "WEBHOOK",
            "nome", "Slack Manutenção",
            "destino", hookUrl,
            "segredoHeader", "whsec-ultra-secret",
            "eventosHabilitados", "ALL"
        );

        mockMvc.perform(post("/api/v1/canais-notificacao")
                .header("Authorization", "Bearer " + tecF1)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(canalBody)))
            .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/canais-notificacao")
                .header("Authorization", "Bearer " + adminF1)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(canalBody)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.possuiSegredo").value(true))
            .andExpect(jsonPath("$.segredoMascarado").value("***"))
            .andExpect(jsonPath("$.destinoSanitizado").value(org.hamcrest.Matchers.endsWith("?***")));

        // 3) Processar evento CertificateCollected duas vezes com mesmo eventId (idempotência!)
        UUID certEventId = UUID.randomUUID();
        var certPayload = objectMapper.valueToTree(Map.of(
            "agendamentoId", UUID.randomUUID().toString(),
            "filialId", filial1.toString(),
            "instrumentoId", UUID.randomUUID().toString(),
            "numeroCertificado", "2026-NOTIF-01",
            "dataCalibracao", "2026-11-30"
        ));
        dispatchService.handleDomainEvent(certEventId, "CertificateCollected", certPayload);
        dispatchService.handleDomainEvent(certEventId, "CertificateCollected", certPayload);

        ArgumentCaptor<SimpleMailMessage> mailCaptor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(mailCaptor.capture());
        assertThat(mailCaptor.getValue().getTo()).containsExactly("jose@fabrica.local");
        assertThat(mailCaptor.getValue().getSubject()).contains("2026-NOTIF-01");

        assertThat(receivedWebhooks).hasSize(1);
        assertThat(receivedWebhooks.get(0)).contains("CertificateCollected").contains("2026-NOTIF-01");
        assertThat(lastWebhookSecret.get()).isEqualTo("whsec-ultra-secret");

        assertThat(meterRegistry.counter("fabrica.notifications.sent",
            "channel", "email", "eventType", "CertificateCollected", "outcome", "success").count()).isGreaterThanOrEqualTo(1.0);

        // 4) Consulta paginada {data, meta} + isolamento multi-filial
        mockMvc.perform(get("/api/v1/notificacoes")
                .header("Authorization", "Bearer " + tecF1))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(2))
            .andExpect(jsonPath("$.meta.totalElements").value(2));

        mockMvc.perform(get("/api/v1/notificacoes")
                .header("Authorization", "Bearer " + tecF2)
                .param("filialId", filial1.toString()))
            .andExpect(status().isForbidden());

        // 5) Simular falha de SMTP em BookingFailed e reenviar manualmente
        doThrow(new MailSendException("SMTP indisponivel password=12345")).when(mailSender).send(any(SimpleMailMessage.class));
        dispatchService.handleDomainEvent(UUID.randomUUID(), "BookingFailed", objectMapper.valueToTree(Map.of(
            "agendamentoId", UUID.randomUUID().toString(),
            "filialId", filial1.toString(),
            "motivoFalha", "Metrika HTTP 503"
        )));

        Notificacao failedEmail = notificacaoRepository.findAll().stream()
            .filter(n -> n.getCanal() == CanalTipo.EMAIL && n.getStatus() == StatusNotificacao.FALHA)
            .findFirst().orElseThrow();
        assertThat(failedEmail.getUltimoErro()).doesNotContain("12345").contains("password=***");

        // Reenvio bem-sucedido pelo ADMINISTRADOR
        reset(mailSender);
        doNothing().when(mailSender).send(any(SimpleMailMessage.class));
        mockMvc.perform(post("/api/v1/notificacoes/" + failedEmail.getId() + "/reenviar")
                .header("Authorization", "Bearer " + adminF1))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("ENVIADA"))
            .andExpect(jsonPath("$.tentativas").value(2));
    }

    @Test
    void routesPoisonPillToDltAndProvidesFlywayProdConfigAndNonRootDockerfile() throws Exception {
        Map<String, Object> prodProps = KafkaTestUtils.producerProps(embeddedKafkaBroker);
        prodProps.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        prodProps.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        DefaultKafkaProducerFactory<String, String> pf = new DefaultKafkaProducerFactory<>(prodProps);
        KafkaTemplate<String, String> producer = new KafkaTemplate<>(pf);

        Map<String, Object> consProps = KafkaTestUtils.consumerProps("notif-dlt-" + UUID.randomUUID(), "true", embeddedKafkaBroker);
        consProps.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        try (Consumer<String, String> dltConsumer = new DefaultKafkaConsumerFactory<>(
            consProps, new StringDeserializer(), new StringDeserializer()
        ).createConsumer()) {
            embeddedKafkaBroker.consumeFromAnEmbeddedTopic(dltConsumer, "scheduling.calibration.events.DLT");
            producer.send("scheduling.calibration.events", "bad-notif-key", "{broken-json-payload").get();

            ConsumerRecord<String, String> received = null;
            long deadline = System.currentTimeMillis() + 8000L;
            while (System.currentTimeMillis() < deadline && received == null) {
                for (ConsumerRecord<String, String> r : dltConsumer.poll(Duration.ofMillis(200))) {
                    if ("{broken-json-payload".equals(r.value())) {
                        received = r;
                        break;
                    }
                }
            }
            assertThat(received).as("Poison pill deve ir para scheduling.calibration.events.DLT").isNotNull();
        } finally {
            pf.destroy();
        }

        String flywaySql = Files.readString(Path.of("src/main/resources/db/migration/V1__init.sql"));
        assertThat(flywaySql).contains("destinatario_snapshots").contains("canais_notificacao").contains("notificacoes");

        String prodYml = Files.readString(Path.of("src/main/resources/application-prod.yml"));
        assertThat(prodYml).contains("${MAIL_PASSWORD}").doesNotContain("${MAIL_PASSWORD:").contains("ddl-auto: validate");

        String dockerfile = Files.readString(Path.of("Dockerfile"));
        assertThat(dockerfile).contains("USER fabrica").contains("EXPOSE 8085");
    }

    private String jwt(String login, String role, String filialId) {
        return Jwts.builder()
            .setSubject(login)
            .claim("uid", UUID.randomUUID().toString())
            .claim("role", role)
            .claim("filialId", filialId)
            .claim("tokenType", "ACCESS")
            .setIssuedAt(new Date())
            .setExpiration(new Date(System.currentTimeMillis() + 300_000))
            .signWith(Keys.hmacShaKeyFor(TEST_SECRET.getBytes(StandardCharsets.UTF_8)), SignatureAlgorithm.HS256)
            .compact();
    }
}
