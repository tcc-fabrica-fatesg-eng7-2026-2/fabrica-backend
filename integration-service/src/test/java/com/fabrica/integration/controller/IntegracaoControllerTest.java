package com.fabrica.integration.controller;

import com.fabrica.integration.client.MetrikaApiClient;
import com.fabrica.integration.config.MetrikaProperties;
import com.fabrica.integration.domain.IntegracaoCalibracao;
import com.fabrica.integration.domain.LogIntegracao;
import com.fabrica.integration.domain.StatusIntegracao;
import com.fabrica.integration.domain.TipoOperacaoIntegracao;
import com.fabrica.integration.repository.IntegracaoCalibracaoRepository;
import com.fabrica.integration.repository.LogIntegracaoRepository;
import com.fabrica.integration.support.FakeMetrikaServer;
import com.fabrica.integration.support.TestJwtFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class IntegracaoControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private IntegracaoCalibracaoRepository integracaoRepository;

    @Autowired
    private LogIntegracaoRepository logRepository;

    @Autowired
    private MetrikaProperties metrikaProperties;

    @Autowired
    private MetrikaApiClient metrikaApiClient;

    private FakeMetrikaServer server;

    @BeforeEach
    void setUp() throws IOException {
        integracaoRepository.deleteAll();
        logRepository.deleteAll();
        server = new FakeMetrikaServer();
        metrikaProperties.setBaseUrl(server.baseUrl());
        metrikaApiClient.clearCachedToken();
    }

    @AfterEach
    void tearDown() {
        server.close();
    }

    @Test
    void requiresAuthenticationAndEnforcesMultiFilialIsolationOnStatusAndLogs() throws Exception {
        UUID filialA = UUID.randomUUID();
        UUID filialB = UUID.randomUUID();
        UUID agA = UUID.randomUUID();
        UUID agB = UUID.randomUUID();

        seedIntegracao(agA, filialA, "TAG-A1", "101", "501", StatusIntegracao.AGENDADA);
        seedIntegracao(agB, filialB, "TAG-B1", "102", "502", StatusIntegracao.FALHA_ENVIO);

        seedLog(filialA, agA, TipoOperacaoIntegracao.BOOKING_SENT, true, 201, "Calibração 501 aberta com sucesso.");
        seedLog(filialB, agB, TipoOperacaoIntegracao.BOOKING_FAILED, false, 503, "Erro 503 ao abrir calibração.");

        // Sem token -> 401 RFC 7807
        mockMvc.perform(get("/api/v1/integracoes/status"))
            .andExpect(status().isUnauthorized())
            .andExpect(content().contentTypeCompatibleWith("application/problem+json"));

        // Usuário da Filial A vê apenas Filial A (envelope unificado {data, meta})
        String tokenA = TestJwtFactory.instrumentador(UUID.randomUUID(), filialA);
        mockMvc.perform(get("/api/v1/integracoes/status")
                .header("Authorization", "Bearer " + tokenA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data", hasSize(1)))
            .andExpect(jsonPath("$.data[0].instrumentoTag").value("TAG-A1"))
            .andExpect(jsonPath("$.meta.totalElements").value(1));

        // Usuário da Filial A tentando filtrar Filial B -> 403 RFC 7807
        mockMvc.perform(get("/api/v1/integracoes/status")
                .param("filialId", filialB.toString())
                .header("Authorization", "Bearer " + tokenA))
            .andExpect(status().isForbidden())
            .andExpect(content().contentTypeCompatibleWith("application/problem+json"));

        // Logs da Filial A sem vazar credenciais
        mockMvc.perform(get("/api/v1/integracoes/logs")
                .header("Authorization", "Bearer " + tokenA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data", hasSize(1)))
            .andExpect(jsonPath("$.data[0].tipoOperacao").value("BOOKING_SENT"))
            .andExpect(jsonPath("$.meta.totalElements").value(1))
            .andExpect(content().string(not(containsString("calibre123"))));

        // Usuário da Filial A tentando consultar logs da Filial B -> 403
        mockMvc.perform(get("/api/v1/integracoes/logs")
                .param("filialId", filialB.toString())
                .header("Authorization", "Bearer " + tokenA))
            .andExpect(status().isForbidden());

        // Admin global vê todas as filiais
        mockMvc.perform(get("/api/v1/integracoes/status")
                .header("Authorization", "Bearer " + TestJwtFactory.globalAdmin()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data", hasSize(2)))
            .andExpect(jsonPath("$.meta.totalElements").value(2));
    }

    @Test
    void manualSynchronizationEndpointExecutesPollingAndReturnsSummary() throws Exception {
        UUID filial = UUID.randomUUID();
        int eq1 = server.seedEquipment("POLL-OK");
        int eq2 = server.seedEquipment("POLL-WAIT");
        int calReady = server.seedCalibration(eq1, 99, "CERT-SYNC-01", "2026-11-28", "2026-11-29", "CONFORME");
        int calPending = server.seedCalibration(eq2, 10, null, "2026-11-28", null, null);

        seedIntegracao(UUID.randomUUID(), filial, "POLL-OK", String.valueOf(eq1), String.valueOf(calReady), StatusIntegracao.AGENDADA);
        seedIntegracao(UUID.randomUUID(), filial, "POLL-WAIT", String.valueOf(eq2), String.valueOf(calPending), StatusIntegracao.AGENDADA);

        mockMvc.perform(post("/api/v1/integracoes/sincronizar")
                .header("Authorization", "Bearer " + TestJwtFactory.globalAdmin()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.consultadas").value(2))
            .andExpect(jsonPath("$.certificadosColetados").value(1))
            .andExpect(jsonPath("$.aindaPendentes").value(1))
            .andExpect(jsonPath("$.erros").value(0))
            .andExpect(jsonPath("$.executadoEm").isNotEmpty());
    }

    private void seedIntegracao(
        UUID agendamentoId,
        UUID filialId,
        String tag,
        String extEqId,
        String extCalId,
        StatusIntegracao status
    ) {
        IntegracaoCalibracao i = new IntegracaoCalibracao();
        i.setAgendamentoId(agendamentoId);
        i.setFilialId(filialId);
        i.setInstrumentoId(UUID.randomUUID());
        i.setInstrumentoTag(tag);
        i.setExternalEquipmentId(extEqId);
        i.setExternalCalibrationId(extCalId);
        i.setStatus(status);
        i.setTentativas(1);
        integracaoRepository.saveAndFlush(i);
    }

    private void seedLog(
        UUID filialId,
        UUID agendamentoId,
        TipoOperacaoIntegracao tipo,
        boolean sucesso,
        Integer statusCode,
        String msg
    ) {
        LogIntegracao log = new LogIntegracao();
        log.setFilialId(filialId);
        log.setAgendamentoId(agendamentoId);
        log.setTipoOperacao(tipo);
        log.setSucesso(sucesso);
        log.setCodigoStatusExterno(statusCode);
        log.setMensagem(msg);
        logRepository.saveAndFlush(log);
    }
}
