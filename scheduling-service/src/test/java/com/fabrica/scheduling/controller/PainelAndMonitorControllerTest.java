package com.fabrica.scheduling.controller;

import com.fabrica.scheduling.domain.InstrumentoSnapshot;
import com.fabrica.scheduling.domain.TerceirizadaSnapshot;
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
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PainelAndMonitorControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private InstrumentoSnapshotRepository instrumentoRepository;

    @Autowired
    private TerceirizadaSnapshotRepository terceirizadaRepository;

    private InstrumentoSnapshot saveSnapshot(
        UUID filialId, UUID deptoId, UUID vendorId, String tag,
        boolean auto, LocalDate proxima, int periodicidade
    ) {
        InstrumentoSnapshot s = new InstrumentoSnapshot();
        s.setId(UUID.randomUUID());
        s.setFilialId(filialId);
        s.setDepartamentoId(deptoId);
        s.setDepartamentoNome("LABORATÓRIO");
        s.setTerceirizadaPadraoId(vendorId);
        s.setTag(tag);
        s.setNome("Instrumento " + tag);
        s.setPeriodicidadeDias(periodicidade);
        s.setAgendamentoAutomatico(auto);
        s.setAtivo(true);
        s.setDataProximaCalibracao(proxima);
        return instrumentoRepository.saveAndFlush(s);
    }

    @Test
    void shouldUpdateCronogramaListPainelBySituacaoAndRunMonitorWithoutDuplicates() throws Exception {
        UUID filial1 = UUID.randomUUID();
        UUID filial2 = UUID.randomUUID();
        UUID depto1 = UUID.randomUUID();

        TerceirizadaSnapshot vendor = new TerceirizadaSnapshot();
        vendor.setId(UUID.randomUUID());
        vendor.setNome("SUPORTY");
        vendor.setAtivo(true);
        vendor = terceirizadaRepository.saveAndFlush(vendor);

        InstrumentoSnapshot noPrazo = saveSnapshot(filial1, depto1, vendor.getId(), "GAB-01", true, LocalDate.now().plusDays(90), 180);
        InstrumentoSnapshot calibrarAuto = saveSnapshot(filial1, depto1, vendor.getId(), "GAB-02", true, LocalDate.now().plusDays(10), 180);
        InstrumentoSnapshot atrasadoManual = saveSnapshot(filial1, depto1, vendor.getId(), "GAB-03", false, LocalDate.now().minusDays(5), 365);
        InstrumentoSnapshot autoSemVendor = saveSnapshot(filial1, depto1, null, "GAB-04", true, LocalDate.now().plusDays(5), 180);
        InstrumentoSnapshot semCronograma = saveSnapshot(filial1, depto1, vendor.getId(), "GAB-05", false, null, 180);

        String adminF1 = TestJwtFactory.localAdmin(filial1);

        // Atualizar cronograma calculando dataProximaCalibracao = dataUltimaCalibracao + 180
        LocalDate baseDate = LocalDate.now().minusDays(10);
        mockMvc.perform(put("/api/v1/instrumentos/" + semCronograma.getId() + "/cronograma")
                .header("Authorization", "Bearer " + adminF1)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "dataUltimaCalibracao", baseDate.toString(),
                    "ultimoNumeroCertificado", "2026-03883"
                ))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.dataProximaCalibracao").value(baseDate.plusDays(180).toString()))
            .andExpect(jsonPath("$.situacaoPrazo").value("NO_PRAZO"))
            .andExpect(jsonPath("$.ultimoNumeroCertificado").value("2026-03883"));

        // Filtro por situacaoPrazo=ATRASADO
        mockMvc.perform(get("/api/v1/painel/vencimentos")
                .header("Authorization", "Bearer " + adminF1)
                .param("situacaoPrazo", "ATRASADO"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data", hasSize(1)))
            .andExpect(jsonPath("$.data[0].tag").value("GAB-03"));

        // Isolamento multi-filial -> 403
        mockMvc.perform(get("/api/v1/painel/vencimentos")
                .header("Authorization", "Bearer " + adminF1)
                .param("filialId", filial2.toString()))
            .andExpect(status().isForbidden());

        // Execução 1 do monitoramento:
        // GAB-02 (auto com vendor) -> 1 automático (SOLICITACAO_ENVIADA)
        // GAB-03 (manual) + GAB-04 (auto SEM vendor -> fallback) -> 2 pendentes (PENDENTE_APROVACAO)
        mockMvc.perform(post("/api/v1/monitoramento/executar")
                .header("Authorization", "Bearer " + TestJwtFactory.globalAdmin()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.agendamentosCriadosAutomaticos").value(1))
            .andExpect(jsonPath("$.agendamentosCriadosPendentes").value(2))
            .andExpect(jsonPath("$.ignoradosJaAbertos").value(0));

        // Execução 2 imediata: 0 novos agendamentos, 3 ignorados por já estarem abertos
        mockMvc.perform(post("/api/v1/monitoramento/executar")
                .header("Authorization", "Bearer " + TestJwtFactory.globalAdmin()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.agendamentosCriadosAutomaticos").value(0))
            .andExpect(jsonPath("$.agendamentosCriadosPendentes").value(0))
            .andExpect(jsonPath("$.ignoradosJaAbertos").value(3));
    }
}
