package com.fabrica.equipment.messaging;

import com.fabrica.equipment.support.TestJwtFactory;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
    "equipment.kafka.enabled=true",
    "spring.kafka.bootstrap-servers=${spring.embedded.kafka.brokers}"
})
@AutoConfigureMockMvc
@EmbeddedKafka(partitions = 1, topics = {
    "equipment.tenant.events",
    "equipment.department.events",
    "equipment.vendor.events",
    "equipment.instrument.events"
})
@DirtiesContext
class EquipmentEventPublisherTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private EmbeddedKafkaBroker embeddedKafkaBroker;

    @Test
    void shouldPublishEventsAcrossAllFourTopicsIncludingManualInstruments() throws Exception {
        Map<String, Object> consumerProps = KafkaTestUtils.consumerProps("equipment-test-group", "true", embeddedKafkaBroker);
        consumerProps.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        Consumer<String, String> consumer = new DefaultKafkaConsumerFactory<>(
            consumerProps,
            new StringDeserializer(),
            new StringDeserializer()
        ).createConsumer();
        consumer.subscribe(List.of(
            "equipment.tenant.events",
            "equipment.department.events",
            "equipment.vendor.events",
            "equipment.instrument.events"
        ));

        try {
            String admin = TestJwtFactory.globalAdmin();

            MvcResult fRes = mockMvc.perform(post("/api/v1/filiais")
                    .header("Authorization", "Bearer " + admin)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(Map.of(
                        "nome", "Filial Kafka",
                        "cnpj", "91111111000101"
                    ))))
                .andExpect(status().isCreated())
                .andReturn();
            String filialId = objectMapper.readTree(fRes.getResponse().getContentAsString()).get("id").asText();

            MvcResult dRes = mockMvc.perform(post("/api/v1/departamentos")
                    .header("Authorization", "Bearer " + admin)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(Map.of(
                        "filialId", filialId,
                        "nome", "ATOMATADOS"
                    ))))
                .andExpect(status().isCreated())
                .andReturn();
            String deptoId = objectMapper.readTree(dRes.getResponse().getContentAsString()).get("id").asText();

            MvcResult vRes = mockMvc.perform(post("/api/v1/terceirizadas")
                    .header("Authorization", "Bearer " + admin)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(Map.of(
                        "nome", "SUPORTY KFK",
                        "cnpj", "92222222000102"
                    ))))
                .andExpect(status().isCreated())
                .andReturn();
            String vendorId = objectMapper.readTree(vRes.getResponse().getContentAsString()).get("id").asText();

            // Instrumento MANUAL (agendamentoAutomatico = false) DEVE publicar evento CQRS!
            Map<String, Object> instBody = new HashMap<>();
            instBody.put("filialId", filialId);
            instBody.put("departamentoId", deptoId);
            instBody.put("terceirizadaPadraoId", vendorId);
            instBody.put("tag", "CIT-6023A");
            instBody.put("nome", "CONDUTIVÍMETRO DIGITAL");
            instBody.put("localizacao", "VOLPAK NOVA");
            instBody.put("unidadeMedida", "mS/cm");
            instBody.put("classificacao", "PCC");
            instBody.put("equipamentoCritico", true);
            instBody.put("frequencia", "SEMESTRAL");
            instBody.put("agendamentoAutomatico", false);

            mockMvc.perform(post("/api/v1/instrumentos")
                    .header("Authorization", "Bearer " + admin)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(instBody)))
                .andExpect(status().isCreated());

            Map<String, JsonNode> receivedByTopic = new HashMap<>();
            long deadline = System.currentTimeMillis() + 8000L;
            while (receivedByTopic.size() < 4 && System.currentTimeMillis() < deadline) {
                ConsumerRecords<String, String> records = consumer.poll(Duration.ofMillis(300));
                for (ConsumerRecord<String, String> rec : records) {
                    receivedByTopic.put(rec.topic(), objectMapper.readTree(rec.value()));
                }
            }

            assertEquals(4, receivedByTopic.size(), "Todos os 4 tópicos CQRS devem receber eventos");
            assertEquals("TenantCreated", receivedByTopic.get("equipment.tenant.events").get("eventType").asText());
            assertEquals("DepartmentCreated", receivedByTopic.get("equipment.department.events").get("eventType").asText());
            assertEquals("VendorCreated", receivedByTopic.get("equipment.vendor.events").get("eventType").asText());

            JsonNode instEvent = receivedByTopic.get("equipment.instrument.events");
            assertEquals("InstrumentCreated", instEvent.get("eventType").asText());
            assertEquals("1.0", instEvent.get("schemaVersion").asText());
            assertEquals("CIT-6023A", instEvent.get("payload").get("tag").asText());
            assertFalse(instEvent.get("payload").get("agendamentoAutomatico").asBoolean());
            assertEquals(180, instEvent.get("payload").get("periodicidadeDias").asInt());
        } finally {
            consumer.close();
        }
    }
}
