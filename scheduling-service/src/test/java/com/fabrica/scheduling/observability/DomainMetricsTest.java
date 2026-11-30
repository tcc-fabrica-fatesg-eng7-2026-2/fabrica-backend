package com.fabrica.scheduling.observability;

import com.fabrica.scheduling.domain.AgendamentoCalibracao;
import com.fabrica.scheduling.domain.CertificadoCalibracao;
import com.fabrica.scheduling.domain.InstrumentoSnapshot;
import com.fabrica.scheduling.domain.StatusAgendamento;
import com.fabrica.scheduling.domain.StatusValidacaoCertificado;
import com.fabrica.scheduling.domain.TerceirizadaSnapshot;
import com.fabrica.scheduling.domain.TipoOrigemAgendamento;
import com.fabrica.scheduling.dto.ValidarCertificadoRequest;
import com.fabrica.scheduling.repository.AgendamentoCalibracaoRepository;
import com.fabrica.scheduling.repository.CertificadoCalibracaoRepository;
import com.fabrica.scheduling.repository.InstrumentoSnapshotRepository;
import com.fabrica.scheduling.repository.TerceirizadaSnapshotRepository;
import com.fabrica.scheduling.security.AuthenticatedActor;
import com.fabrica.scheduling.service.CertificadoService;
import com.fabrica.scheduling.service.VencimentoMonitorService;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class DomainMetricsTest {

    @Autowired
    private MeterRegistry meterRegistry;

    @Autowired
    private VencimentoMonitorService monitorService;

    @Autowired
    private CertificadoService certificadoService;

    @Autowired
    private InstrumentoSnapshotRepository instrumentoRepository;

    @Autowired
    private TerceirizadaSnapshotRepository terceirizadaRepository;

    @Autowired
    private AgendamentoCalibracaoRepository agendamentoRepository;

    @Autowired
    private CertificadoCalibracaoRepository certificadoRepository;

    @BeforeEach
    void setUp() {
        certificadoRepository.deleteAll();
        agendamentoRepository.deleteAll();
        instrumentoRepository.deleteAll();
        terceirizadaRepository.deleteAll();
    }

    @Test
    void recordsMonitorRunsDispatchedBookingsAndValidatedCertificatesMetrics() {
        UUID filialId = UUID.randomUUID();
        UUID vendorId = UUID.randomUUID();
        UUID instId = UUID.randomUUID();

        TerceirizadaSnapshot vendor = new TerceirizadaSnapshot();
        vendor.setId(vendorId);
        vendor.setNome("SUPORTY");
        vendor.setCnpj("12345678000199");
        vendor.setCodigoExterno("1213");
        vendor.setAtivo(true);
        vendor.setUpdatedAt(Instant.now());
        terceirizadaRepository.saveAndFlush(vendor);

        InstrumentoSnapshot inst = new InstrumentoSnapshot();
        inst.setId(instId);
        inst.setFilialId(filialId);
        inst.setDepartamentoId(UUID.randomUUID());
        inst.setDepartamentoNome("UTILIDADES");
        inst.setTerceirizadaPadraoId(vendorId);
        inst.setTag("MET-001");
        inst.setNome("Manômetro");
        inst.setFrequencia("SEMESTRAL");
        inst.setPeriodicidadeDias(180);
        inst.setAgendamentoAutomatico(true);
        inst.setAtivo(true);
        inst.setDataProximaCalibracao(LocalDate.now().plusDays(5));
        inst.setUpdatedAt(Instant.now());
        instrumentoRepository.saveAndFlush(inst);

        double runsBefore = count("fabrica.calibration.monitor.runs", "outcome", "success");
        double dispatchedBefore = count("fabrica.calibration.bookings.dispatched", "origin", "AUTOMATICO");

        monitorService.executarMonitoramento();

        assertThat(count("fabrica.calibration.monitor.runs", "outcome", "success"))
            .isEqualTo(runsBefore + 1.0);
        assertThat(count("fabrica.calibration.bookings.dispatched", "origin", "AUTOMATICO"))
            .isEqualTo(dispatchedBefore + 1.0);

        AgendamentoCalibracao ag = new AgendamentoCalibracao();
        ag.setFilialId(filialId);
        ag.setInstrumentoId(instId);
        ag.setTerceirizadaId(vendorId);
        ag.setTipoOrigem(TipoOrigemAgendamento.MANUAL);
        ag.setStatus(StatusAgendamento.AGUARDANDO_VALIDACAO);
        ag.setDataPrevista(LocalDate.now());
        ag = agendamentoRepository.saveAndFlush(ag);

        CertificadoCalibracao cert = new CertificadoCalibracao();
        cert.setFilialId(filialId);
        cert.setAgendamentoId(ag.getId());
        cert.setInstrumentoId(instId);
        cert.setNumeroCertificado("CERT-MET-01");
        cert.setDataCalibracao(LocalDate.now());
        cert.setDataEmissaoCertificado(LocalDate.now());
        cert.setStatusValidacao(StatusValidacaoCertificado.AGUARDANDO_VALIDACAO);
        cert = certificadoRepository.saveAndFlush(cert);

        double validatedBefore = count("fabrica.calibration.certificates.validated", "decision", "APROVADO");
        AuthenticatedActor actor = new AuthenticatedActor(UUID.randomUUID().toString(), "admin", "ADMINISTRADOR", "-1");
        certificadoService.validar(cert.getId(), new ValidarCertificadoRequest(
            StatusValidacaoCertificado.APROVADO,
            0.05,
            "50%",
            0.05,
            0.10,
            "bar",
            false,
            "OK"
        ), actor);

        assertThat(count("fabrica.calibration.certificates.validated", "decision", "APROVADO"))
            .isEqualTo(validatedBefore + 1.0);
    }

    private double count(String metricName, String tagKey, String tagVal) {
        Counter counter = meterRegistry.find(metricName).tag(tagKey, tagVal).counter();
        return counter != null ? counter.count() : 0.0;
    }
}
