package com.fabrica.integration.observability;

import com.fabrica.integration.client.MetrikaApiClient;
import com.fabrica.integration.config.MetrikaProperties;
import com.fabrica.integration.repository.EventoProcessadoRepository;
import com.fabrica.integration.repository.IntegracaoCalibracaoRepository;
import com.fabrica.integration.repository.LogIntegracaoRepository;
import com.fabrica.integration.repository.MapeamentoEquipamentoExternoRepository;
import com.fabrica.integration.service.CalibrationBookingService;
import com.fabrica.integration.service.CertificatePollingService;
import com.fabrica.integration.support.FakeMetrikaServer;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class DomainMetricsTest {

    @Autowired
    private MeterRegistry meterRegistry;

    @Autowired
    private CalibrationBookingService bookingService;

    @Autowired
    private CertificatePollingService pollingService;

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

    @Autowired
    private ObjectMapper objectMapper;

    private FakeMetrikaServer server;

    @BeforeEach
    void setUp() throws IOException {
        integracaoRepository.deleteAll();
        mapeamentoRepository.deleteAll();
        logRepository.deleteAll();
        eventoProcessadoRepository.deleteAll();

        server = new FakeMetrikaServer();
        metrikaProperties.setBaseUrl(server.baseUrl());
        metrikaApiClient.clearCachedToken();
    }

    @AfterEach
    void tearDown() {
        server.close();
    }

    @Test
    void recordsIntegrationBookingsDlqPollingCyclesAndCertificatesCollectedMetrics() {
        UUID filialId = UUID.randomUUID();
        UUID instOk = UUID.randomUUID();
        UUID agOk = UUID.randomUUID();

        double okBefore = count("fabrica.integration.bookings", "outcome", "succeeded");
        double failBefore = count("fabrica.integration.bookings", "outcome", "failed");
        double dlqBefore = count("fabrica.integration.dlq.messages", "reason", "http_5xx");
        double collectedBefore = count("fabrica.integration.certificates.collected", "outcome", "collected");
        long cyclesBefore = timerCount("fabrica.integration.polling.cycles", "outcome", "success");

        bookingService.processBookCommand(UUID.randomUUID(), "corr-1", objectMapper.valueToTree(payload(agOk, filialId, instOk, "MET-OK")));
        assertThat(count("fabrica.integration.bookings", "outcome", "succeeded")).isEqualTo(okBefore + 1.0);

        String extCalId = integracaoRepository.findByAgendamentoId(agOk).orElseThrow().getExternalCalibrationId();
        server.finishCalibration(Integer.parseInt(extCalId), "CERT-OBS-01", "2026-11-30", "2026-11-30", "CONFORME");

        pollingService.sincronizarCertificados();
        assertThat(timerCount("fabrica.integration.polling.cycles", "outcome", "success")).isEqualTo(cyclesBefore + 1L);
        assertThat(count("fabrica.integration.certificates.collected", "outcome", "collected")).isEqualTo(collectedBefore + 1.0);

        server.setForceBookingUnavailable(true);
        bookingService.processBookCommand(UUID.randomUUID(), "corr-2", objectMapper.valueToTree(payload(UUID.randomUUID(), filialId, UUID.randomUUID(), "MET-ERR")));
        assertThat(count("fabrica.integration.bookings", "outcome", "failed")).isEqualTo(failBefore + 1.0);
        assertThat(count("fabrica.integration.dlq.messages", "reason", "http_5xx")).isEqualTo(dlqBefore + 1.0);
    }

    private Map<String, Object> payload(UUID agendamentoId, UUID filialId, UUID instrumentoId, String tag) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("agendamentoId", agendamentoId);
        p.put("filialId", filialId);
        p.put("instrumentoId", instrumentoId);
        p.put("instrumentoTag", tag);
        p.put("localizacao", "UTILIDADES");
        p.put("periodicidadeDias", 180);
        p.put("terceirizadaCodigoExterno", "1213");
        p.put("dataPrevista", "2026-12-10");
        return p;
    }

    private double count(String metricName, String tagKey, String tagVal) {
        Counter counter = meterRegistry.find(metricName).tag(tagKey, tagVal).counter();
        return counter != null ? counter.count() : 0.0;
    }

    private long timerCount(String metricName, String tagKey, String tagVal) {
        Timer timer = meterRegistry.find(metricName).tag(tagKey, tagVal).timer();
        return timer != null ? timer.count() : 0L;
    }
}
