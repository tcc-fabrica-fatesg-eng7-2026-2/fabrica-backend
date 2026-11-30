package com.fabrica.integration.spec007;

import com.fabrica.integration.client.MetrikaApiClient;
import com.fabrica.integration.domain.IntegracaoCalibracao;
import com.fabrica.integration.domain.StatusIntegracao;
import com.fabrica.integration.domain.TipoOperacaoIntegracao;
import com.fabrica.integration.repository.IntegracaoCalibracaoRepository;
import com.fabrica.integration.repository.LogIntegracaoRepository;
import com.fabrica.integration.repository.OutboxEventRepository;
import com.fabrica.integration.service.CalibrationBookingService;
import com.fabrica.integration.service.CertificatePollingService;
import com.fabrica.integration.support.FakeMetrikaServer;
import com.fabrica.integration.support.TestJwtFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class CertificatePdfAndCancelTest {

    private static FakeMetrikaServer fakeMetrika;

    @DynamicPropertySource
    static void registerProps(DynamicPropertyRegistry registry) throws IOException {
        if (fakeMetrika == null) {
            fakeMetrika = new FakeMetrikaServer();
        }
        registry.add("integration.metrika.base-url", () -> fakeMetrika.baseUrl());
    }

    @AfterAll
    static void shutdownServer() {
        if (fakeMetrika != null) {
            fakeMetrika.close();
            fakeMetrika = null;
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private IntegracaoCalibracaoRepository integracaoRepository;

    @Autowired
    private LogIntegracaoRepository logRepository;

    @Autowired
    private OutboxEventRepository outboxRepository;

    @Autowired
    private CalibrationBookingService bookingService;

    @Autowired
    private CertificatePollingService pollingService;

    @Autowired
    private MetrikaApiClient metrikaApiClient;

    @Autowired
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        fakeMetrika.reset();
        metrikaApiClient.clearCachedToken();
        logRepository.deleteAll();
        outboxRepository.deleteAll();
        integracaoRepository.deleteAll();
    }

    @Test
    void downloadsCertificatePdfViaAuthenticatedProxyAndEnforcesMultiFilialAndAvailability() throws Exception {
        UUID filial1 = UUID.randomUUID();
        UUID filial2 = UUID.randomUUID();
        UUID agendamentoId = UUID.randomUUID();

        int eqId = fakeMetrika.seedEquipment("PDF-01");
        int calId = fakeMetrika.seedCalibration(eqId, 99, "2026-PDF-99", "2026-11-01", "2026-11-02", "conforme");

        IntegracaoCalibracao ic = new IntegracaoCalibracao();
        ic.setAgendamentoId(agendamentoId);
        ic.setFilialId(filial1);
        ic.setInstrumentoId(UUID.randomUUID());
        ic.setInstrumentoTag("PDF-01");
        ic.setExternalEquipmentId(String.valueOf(eqId));
        ic.setExternalCalibrationId(String.valueOf(calId));
        ic.setStatus(StatusIntegracao.CERTIFICADO_COLETADO);
        ic.setNumeroCertificadoColetado("2026-PDF-99");
        integracaoRepository.saveAndFlush(ic);

        // Forçar expiração para provar reauth transparente no proxy
        fakeMetrika.expireCurrentToken();

        byte[] body = mockMvc.perform(get("/api/v1/integracoes/" + agendamentoId + "/certificado/pdf")
                .header("Authorization", "Bearer " + TestJwtFactory.instrumentador(UUID.randomUUID(), filial1)))
            .andExpect(status().isOk())
            .andExpect(content().contentType(MediaType.APPLICATION_PDF))
            .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("certificado-2026-PDF-99.pdf")))
            .andReturn()
            .getResponse()
            .getContentAsByteArray();

        assertThat(new String(body)).startsWith("%PDF-1.4").contains("2026-PDF-99");
        assertThat(logRepository.findAll()).anyMatch(l -> l.getTipoOperacao() == TipoOperacaoIntegracao.PDF_DOWNLOADED);

        // Isolamento multi-filial -> 403 RFC 7807
        mockMvc.perform(get("/api/v1/integracoes/" + agendamentoId + "/certificado/pdf")
                .header("Authorization", "Bearer " + TestJwtFactory.instrumentador(UUID.randomUUID(), filial2)))
            .andExpect(status().isForbidden())
            .andExpect(content().contentTypeCompatibleWith("application/problem+json"));

        // Agendamento inexistente -> 404 RFC 7807
        mockMvc.perform(get("/api/v1/integracoes/" + UUID.randomUUID() + "/certificado/pdf")
                .header("Authorization", "Bearer " + TestJwtFactory.globalAdmin()))
            .andExpect(status().isNotFound())
            .andExpect(content().contentTypeCompatibleWith("application/problem+json"));

        // Integração ainda AGENDADA (sem certificado coletado) -> 409 RFC 7807
        UUID pendingAg = UUID.randomUUID();
        IntegracaoCalibracao pending = new IntegracaoCalibracao();
        pending.setAgendamentoId(pendingAg);
        pending.setFilialId(filial1);
        pending.setInstrumentoId(UUID.randomUUID());
        pending.setInstrumentoTag("PDF-02");
        pending.setExternalCalibrationId(String.valueOf(calId));
        pending.setStatus(StatusIntegracao.AGENDADA);
        integracaoRepository.saveAndFlush(pending);

        mockMvc.perform(get("/api/v1/integracoes/" + pendingAg + "/certificado/pdf")
                .header("Authorization", "Bearer " + TestJwtFactory.instrumentador(UUID.randomUUID(), filial1)))
            .andExpect(status().isConflict())
            .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
    }

    @Test
    void cancelsExternalCalibrationInMetrikaStopsPollingAndPublishesBookingCancelledIdempotently() {
        UUID filialId = UUID.randomUUID();
        UUID agendamentoId = UUID.randomUUID();
        UUID instId = UUID.randomUUID();

        int eqId = fakeMetrika.seedEquipment("CANCEL-01");
        int calId = fakeMetrika.seedCalibration(eqId, 10, null, "2026-11-20", null, null);

        IntegracaoCalibracao ic = new IntegracaoCalibracao();
        ic.setAgendamentoId(agendamentoId);
        ic.setFilialId(filialId);
        ic.setInstrumentoId(instId);
        ic.setInstrumentoTag("CANCEL-01");
        ic.setExternalEquipmentId(String.valueOf(eqId));
        ic.setExternalCalibrationId(String.valueOf(calId));
        ic.setStatus(StatusIntegracao.AGENDADA);
        integracaoRepository.saveAndFlush(ic);

        var payload = objectMapper.valueToTree(Map.of(
            "agendamentoId", agendamentoId.toString(),
            "filialId", filialId.toString(),
            "instrumentoId", instId.toString(),
            "externalCalibrationId", String.valueOf(calId),
            "motivo", "Instrumento retirado de operação"
        ));

        UUID eventId = UUID.randomUUID();
        bookingService.handleCancelCommand(eventId, "corr-cancel-1", payload);
        // Reentrega duplicada com outro eventId (404 no Metrika ou já CANCELADA -> idempotente)
        bookingService.handleCancelCommand(UUID.randomUUID(), "corr-cancel-2", payload);

        IntegracaoCalibracao updated = integracaoRepository.findByAgendamentoId(agendamentoId).orElseThrow();
        assertThat(updated.getStatus()).isEqualTo(StatusIntegracao.CANCELADA);
        assertThat(fakeMetrika.getDeletedCalibrationIds()).contains(calId);
        assertThat(outboxRepository.findAll()).anyMatch(o -> "BookingCancelled".equals(o.getEventType()));
        assertThat(logRepository.findAll()).anyMatch(l -> l.getTipoOperacao() == TipoOperacaoIntegracao.BOOKING_CANCELLED);

        // Polling subsequente não consulta mais a calibração cancelada
        var summary = pollingService.sincronizarCertificados();
        assertThat(summary.consultadas()).isZero();
    }
}
