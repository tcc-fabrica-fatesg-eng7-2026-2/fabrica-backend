package com.fabrica.scheduling.controller;

import com.fabrica.scheduling.domain.AgendamentoCalibracao;
import com.fabrica.scheduling.domain.InstrumentoSnapshot;
import com.fabrica.scheduling.domain.StatusAgendamento;
import com.fabrica.scheduling.domain.TerceirizadaSnapshot;
import com.fabrica.scheduling.repository.AgendamentoCalibracaoRepository;
import com.fabrica.scheduling.repository.InstrumentoSnapshotRepository;
import com.fabrica.scheduling.repository.TerceirizadaSnapshotRepository;
import com.fabrica.scheduling.support.TestJwtFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AgendamentoControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private InstrumentoSnapshotRepository instrumentoRepository;

    @Autowired
    private TerceirizadaSnapshotRepository terceirizadaRepository;

    @Autowired
    private AgendamentoCalibracaoRepository agendamentoRepository;

    @Test
    void shouldManageAgendamentoLifecycleEnforceNoDuplicatesAndStateMachine() throws Exception {
        UUID filial1 = UUID.randomUUID();
        UUID filial2 = UUID.randomUUID();
        UUID instUserId = UUID.randomUUID();

        TerceirizadaSnapshot vendor = new TerceirizadaSnapshot();
        vendor.setId(UUID.randomUUID());
        vendor.setNome("SUPORTY");
        vendor.setAtivo(true);
        vendor = terceirizadaRepository.saveAndFlush(vendor);

        InstrumentoSnapshot inst = new InstrumentoSnapshot();
        inst.setId(UUID.randomUUID());
        inst.setFilialId(filial1);
        inst.setDepartamentoId(UUID.randomUUID());
        inst.setTerceirizadaPadraoId(vendor.getId());
        inst.setTag("TE-8530");
        inst.setNome("PT-100");
        inst.setPeriodicidadeDias(180);
        inst.setAtivo(true);
        inst = instrumentoRepository.saveAndFlush(inst);

        String tokenF1 = TestJwtFactory.instrumentador(instUserId, filial1);
        String tokenF2 = TestJwtFactory.localAdmin(filial2);

        // Criar agendamento manual em PENDENTE_APROVACAO
        MvcResult created = mockMvc.perform(post("/api/v1/agendamentos")
                .header("Authorization", "Bearer " + tokenF1)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "instrumentoId", inst.getId().toString(),
                    "dataPrevista", LocalDate.now().plusDays(7).toString(),
                    "enviarImediatamente", false,
                    "observacao", "Calibração preventiva"
                ))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("PENDENTE_APROVACAO"))
            .andExpect(jsonPath("$.tipoOrigem").value("MANUAL"))
            .andReturn();

        UUID agendamentoId = UUID.fromString(objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asText());

        // Duplicidade enquanto aberto -> 409 RFC 7807
        mockMvc.perform(post("/api/v1/agendamentos")
                .header("Authorization", "Bearer " + tokenF1)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "instrumentoId", inst.getId().toString(),
                    "dataPrevista", LocalDate.now().plusDays(10).toString()
                ))))
            .andExpect(status().isConflict())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Outro tenant -> 403
        mockMvc.perform(get("/api/v1/agendamentos/" + agendamentoId)
                .header("Authorization", "Bearer " + tokenF2))
            .andExpect(status().isForbidden());

        // Aprovar -> SOLICITACAO_ENVIADA
        mockMvc.perform(post("/api/v1/agendamentos/" + agendamentoId + "/aprovar")
                .header("Authorization", "Bearer " + tokenF1)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "terceirizadaId", vendor.getId().toString()
                ))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("SOLICITACAO_ENVIADA"))
            .andExpect(jsonPath("$.aprovadoPorInstrumentadorId").value(instUserId.toString()));

        // Aprovar novamente em estado inválido -> 409
        mockMvc.perform(post("/api/v1/agendamentos/" + agendamentoId + "/aprovar")
                .header("Authorization", "Bearer " + tokenF1)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isConflict());

        // Simular FALHA_INTEGRACAO e testar reenviar
        AgendamentoCalibracao entity = agendamentoRepository.findById(agendamentoId).orElseThrow();
        entity.setStatus(StatusAgendamento.FALHA_INTEGRACAO);
        entity.setMotivoFalha("Timeout API terceirizada");
        agendamentoRepository.saveAndFlush(entity);

        mockMvc.perform(post("/api/v1/agendamentos/" + agendamentoId + "/reenviar")
                .header("Authorization", "Bearer " + tokenF1))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("SOLICITACAO_ENVIADA"));

        // Cancelar
        mockMvc.perform(post("/api/v1/agendamentos/" + agendamentoId + "/cancelar")
                .header("Authorization", "Bearer " + tokenF1)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("motivo", "Instrumento em manutenção mecânica"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CANCELADO"));

        // Cancelar novamente -> 409
        mockMvc.perform(post("/api/v1/agendamentos/" + agendamentoId + "/cancelar")
                .header("Authorization", "Bearer " + tokenF1)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("motivo", "Duplicado"))))
            .andExpect(status().isConflict());
    }
}
