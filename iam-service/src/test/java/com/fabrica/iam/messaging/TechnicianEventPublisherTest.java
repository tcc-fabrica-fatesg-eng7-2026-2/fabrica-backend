package com.fabrica.iam.messaging;

import com.fabrica.iam.domain.Instrumentador;
import com.fabrica.iam.repository.InstrumentadorRepository;
import com.fabrica.iam.security.JwtService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
    "iam.kafka.enabled=true",
    "spring.kafka.bootstrap-servers=${spring.embedded.kafka.brokers}"
})
@AutoConfigureMockMvc
@EmbeddedKafka(partitions = 1, topics = {"iam.technician.events"})
@DirtiesContext
class TechnicianEventPublisherTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private InstrumentadorRepository repository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private EmbeddedKafkaBroker embeddedKafkaBroker;

    @Test
    void shouldPublishCreatedUpdatedAndDeactivatedEventsWithoutSensitiveData() throws Exception {
        Map<String, Object> consumerProps = KafkaTestUtils.consumerProps("iam-test-group", "true", embeddedKafkaBroker);
        consumerProps.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        Consumer<String, String> consumer = new DefaultKafkaConsumerFactory<>(
            consumerProps,
            new StringDeserializer(),
            new StringDeserializer()
        ).createConsumer();
        consumer.subscribe(Collections.singletonList("iam.technician.events"));

        try {
            Instrumentador admin = repository.findByLoginIgnoreCase("admin").orElseThrow();
            String token = jwtService.generateAccessToken(admin);

            MvcResult created = mockMvc.perform(post("/api/v1/instrumentadores")
                    .header("Authorization", "Bearer " + token)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(Map.of(
                        "nome", "Daniel Douglas",
                        "matricula", "INST-KFK-01",
                        "email", "daniel.kfk@fabrica.local",
                        "telefone", "(62) 99659-0547",
                        "login", "daniel.kfk",
                        "senha", "senha123",
                        "role", "INSTRUMENTADOR",
                        "filialId", "filial-neropolis"
                    ))))
                .andExpect(status().isCreated())
                .andReturn();

            UUID id = UUID.fromString(objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asText());

            mockMvc.perform(patch("/api/v1/instrumentadores/" + id)
                    .header("Authorization", "Bearer " + token)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(Map.of("nome", "Daniel D. Melo"))))
                .andExpect(status().isOk());

            mockMvc.perform(delete("/api/v1/instrumentadores/" + id)
                    .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

            List<ConsumerRecord<String, String>> collected = new ArrayList<>();
            long deadline = System.currentTimeMillis() + 8000L;
            while (collected.size() < 3 && System.currentTimeMillis() < deadline) {
                ConsumerRecords<String, String> batch = consumer.poll(Duration.ofMillis(300));
                batch.forEach(collected::add);
            }

            assertEquals(3, collected.size(), "Deve publicar 3 eventos (Created, Updated, Deactivated)");

            List<String> expectedTypes = List.of("TechnicianCreated", "TechnicianUpdated", "TechnicianDeactivated");
            for (int i = 0; i < 3; i++) {
                ConsumerRecord<String, String> rec = collected.get(i);
                assertEquals(id.toString(), rec.key(), "Chave Kafka deve ser o ID do instrumentador");
                assertFalse(rec.value().contains("senha"), "Payload Kafka nunca pode conter senha ou senhaHash");

                JsonNode event = objectMapper.readTree(rec.value());
                assertEquals(expectedTypes.get(i), event.get("eventType").asText());
                assertEquals("1.0", event.get("schemaVersion").asText());
                assertNotNull(event.get("eventId").asText());
                assertNotNull(event.get("occurredAt").asText());
                assertNotNull(event.get("correlationId").asText());
                assertEquals("daniel.kfk", event.get("payload").get("login").asText());
            }

            JsonNode deactivatedEvent = objectMapper.readTree(collected.get(2).value());
            assertFalse(deactivatedEvent.get("payload").get("ativo").asBoolean());
        } finally {
            consumer.close();
        }
    }
}
