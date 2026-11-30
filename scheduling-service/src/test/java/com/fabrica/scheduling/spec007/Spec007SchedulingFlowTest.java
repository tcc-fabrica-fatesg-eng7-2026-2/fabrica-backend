package com.fabrica.scheduling.spec007;

import com.fabrica.scheduling.domain.AgendamentoCalibracao;
import com.fabrica.scheduling.domain.CertificadoCalibracao;
import com.fabrica.scheduling.domain.InstrumentoSnapshot;
import com.fabrica.scheduling.domain.SituacaoPrazo;
import com.fabrica.scheduling.domain.StatusAgendamento;
import com.fabrica.scheduling.domain.StatusValidacaoCertificado;
import com.fabrica.scheduling.domain.TerceirizadaSnapshot;
import com.fabrica.scheduling.domain.TipoOrigemAgendamento;
import com.fabrica.scheduling.dto.CancelarAgendamentoRequest;
import com.fabrica.scheduling.dto.CertificadoResponse;
import com.fabrica.scheduling.dto.ValidarCertificadoRequest;
import com.fabrica.scheduling.repository.AgendamentoCalibracaoRepository;
import com.fabrica.scheduling.repository.CertificadoCalibracaoRepository;
import com.fabrica.scheduling.repository.InstrumentoSnapshotRepository;
import com.fabrica.scheduling.repository.OutboxEventRepository;
import com.fabrica.scheduling.repository.ParametroSnapshotRepository;
import com.fabrica.scheduling.repository.TerceirizadaSnapshotRepository;
import com.fabrica.scheduling.security.AuthenticatedActor;
import com.fabrica.scheduling.service.AgendamentoService;
import com.fabrica.scheduling.service.CertificadoService;
import com.fabrica.scheduling.service.PainelVencimentoService;
import com.fabrica.scheduling.service.SagaOrchestratorService;
import com.fabrica.scheduling.service.SnapshotSyncService;
import com.fabrica.scheduling.service.VencimentoMonitorService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class Spec007SchedulingFlowTest {

    @Autowired private AgendamentoService agendamentoService;
    @Autowired private CertificadoService certificadoService;
    @Autowired private SagaOrchestratorService sagaOrchestrator;
    @Autowired private SnapshotSyncService snapshotSyncService;
    @Autowired private PainelVencimentoService painelService;
    @Autowired private VencimentoMonitorService monitorService;
    @Autowired private InstrumentoSnapshotRepository instrumentoRepository;
    @Autowired private TerceirizadaSnapshotRepository terceirizadaRepository;
    @Autowired private AgendamentoCalibracaoRepository agendamentoRepository;
    @Autowired private CertificadoCalibracaoRepository certificadoRepository;
    @Autowired private OutboxEventRepository outboxRepository;
    @Autowired private ParametroSnapshotRepository parametroRepository;
    @Autowired private ObjectMapper objectMapper;

    @BeforeEach
    @AfterEach
    void cleanDatabase() {
        certificadoRepository.deleteAll();
        agendamentoRepository.deleteAll();
        outboxRepository.deleteAll();
        parametroRepository.deleteAll();
        instrumentoRepository.deleteAll();
        terceirizadaRepository.deleteAll();
    }

    @Test
    void publishesCancelCommandOnlyWhenAlreadyDispatchedAndIgnoresLateCertificateAfterCancel() {
        UUID filialId = UUID.randomUUID();
        InstrumentoSnapshot inst = saveInstrument(filialId, null, "CANC-01", LocalDate.now().plusDays(10));
        AuthenticatedActor admin = new AuthenticatedActor(UUID.randomUUID().toString(), "admin", "ADMINISTRADOR", "-1");

        // 1) Agendamento em PENDENTE_APROVACAO -> cancelar não emite comando externo
        AgendamentoCalibracao pending = new AgendamentoCalibracao();
        pending.setFilialId(filialId);
        pending.setInstrumentoId(inst.getId());
        pending.setTipoOrigem(TipoOrigemAgendamento.MANUAL);
        pending.setStatus(StatusAgendamento.PENDENTE_APROVACAO);
        pending.setDataPrevista(LocalDate.now());
        pending = agendamentoRepository.saveAndFlush(pending);

        long outboxBefore = outboxRepository.count();
        agendamentoService.cancelar(pending.getId(), new CancelarAgendamentoRequest("Desistência local"), admin);
        assertThat(outboxRepository.count()).isEqualTo(outboxBefore);

        // 2) Agendamento em AGENDADO_TERCEIRIZADA -> cancelar emite CancelExternalCalibrationCommand via Outbox
        AgendamentoCalibracao booked = new AgendamentoCalibracao();
        booked.setFilialId(filialId);
        booked.setInstrumentoId(inst.getId());
        booked.setTipoOrigem(TipoOrigemAgendamento.AUTOMATICO);
        booked.setStatus(StatusAgendamento.AGENDADO_TERCEIRIZADA);
        booked.setExternalCalibrationId("9911");
        booked.setDataPrevista(LocalDate.now());
        booked = agendamentoRepository.saveAndFlush(booked);

        agendamentoService.cancelar(booked.getId(), new CancelarAgendamentoRequest("Equipamento em manutenção"), admin);

        assertThat(outboxRepository.findAll())
            .anyMatch(e -> "CancelExternalCalibrationCommand".equals(e.getEventType())
                && e.getPayloadJson().contains("9911"));

        // 3) CertificateCollected tardio para agendamento já CANCELADO deve ser ignorado
        sagaOrchestrator.handleIntegrationEvent(
            UUID.randomUUID(),
            "CertificateCollected",
            objectMapper.valueToTree(Map.of(
                "agendamentoId", booked.getId().toString(),
                "filialId", filialId.toString(),
                "instrumentoId", inst.getId().toString(),
                "numeroCertificado", "2026-LATE-01",
                "dataCalibracao", LocalDate.now().toString()
            ))
        );
        assertThat(certificadoRepository.existsByAgendamentoId(booked.getId())).isFalse();
    }

    @Test
    void doesNotAdvanceNextCalibrationOnCollectionOrReprovadoAndSupportsCorrectiveRebooking() {
        UUID filialId = UUID.randomUUID();
        LocalDate originalDue = LocalDate.now().minusDays(3);
        InstrumentoSnapshot inst = saveInstrument(filialId, null, "METRO-01", originalDue);
        AuthenticatedActor actor = new AuthenticatedActor(UUID.randomUUID().toString(), "tec", "INSTRUMENTADOR", filialId.toString());

        AgendamentoCalibracao ag = new AgendamentoCalibracao();
        ag.setFilialId(filialId);
        ag.setInstrumentoId(inst.getId());
        ag.setTipoOrigem(TipoOrigemAgendamento.MANUAL);
        ag.setStatus(StatusAgendamento.AGENDADO_TERCEIRIZADA);
        ag.setDataPrevista(LocalDate.now());
        ag = agendamentoRepository.saveAndFlush(ag);

        LocalDate calDate = LocalDate.now();
        sagaOrchestrator.handleIntegrationEvent(
            UUID.randomUUID(),
            "CertificateCollected",
            objectMapper.valueToTree(Map.of(
                "agendamentoId", ag.getId().toString(),
                "filialId", filialId.toString(),
                "instrumentoId", inst.getId().toString(),
                "numeroCertificado", "2026-REP-01",
                "dataCalibracao", calDate.toString()
            ))
        );

        // Coleta NÃO avança dataProximaCalibracao
        assertThat(instrumentoRepository.findById(inst.getId()).orElseThrow().getDataProximaCalibracao())
            .isEqualTo(originalDue);

        CertificadoCalibracao cert = certificadoRepository.findAll().stream()
            .filter(c -> "2026-REP-01".equals(c.getNumeroCertificado())).findFirst().orElseThrow();

        // Validação REPROVADO com reagendarCorretiva = true
        CertificadoResponse validated = certificadoService.validar(
            cert.getId(),
            new ValidarCertificadoRequest(
                StatusValidacaoCertificado.REPROVADO,
                2.5, "100 bar", 2.5, 0.5, "bar", true, "Fora da tolerância", true
            ),
            actor
        );

        assertThat(validated.downloadPdfPath()).isEqualTo("/api/v1/integracoes/" + ag.getId() + "/certificado/pdf");
        assertThat(validated.agendamentoCorretivoId()).isNotNull();
        assertThat(instrumentoRepository.findById(inst.getId()).orElseThrow().getDataProximaCalibracao())
            .isEqualTo(originalDue);

        AgendamentoCalibracao corretivo = agendamentoRepository.findById(validated.agendamentoCorretivoId()).orElseThrow();
        assertThat(corretivo.getStatus()).isEqualTo(StatusAgendamento.PENDENTE_APROVACAO);
    }

    @Test
    void appliesDynamicDiasAntecedenciaPerFilialInPainelAndMonitorAndEmitsDueDetectedEvent() {
        UUID filialA = UUID.randomUUID();
        UUID filialB = UUID.randomUUID();
        TerceirizadaSnapshot vendor = new TerceirizadaSnapshot();
        vendor.setId(UUID.randomUUID());
        vendor.setNome("SUPORTY");
        vendor.setAtivo(true);
        vendor.setUpdatedAt(Instant.now());
        terceirizadaRepository.saveAndFlush(vendor);

        // Ambos vencem em 45 dias (global default = 30 -> ambos NO_PRAZO inicialmente)
        saveInstrument(filialA, vendor.getId(), "DYN-A", LocalDate.now().plusDays(45));
        saveInstrument(filialB, vendor.getId(), "DYN-B", LocalDate.now().plusDays(45));

        // Atualiza DIAS_ANTECEDENCIA_AVISO = 60 apenas para Filial A
        snapshotSyncService.handleParameterEvent(
            UUID.randomUUID(),
            "ParameterUpdated",
            objectMapper.valueToTree(Map.of(
                "chave", "DIAS_ANTECEDENCIA_AVISO",
                "filialId", filialA.toString(),
                "valor", "60",
                "updatedAt", Instant.now().toString()
            ))
        );

        AuthenticatedActor admin = new AuthenticatedActor(UUID.randomUUID().toString(), "admin", "ADMINISTRADOR", "-1");
        var calibrarA = painelService.list(filialA, null, SituacaoPrazo.CALIBRAR, null, null, 0, 10, admin);
        var calibrarB = painelService.list(filialB, null, SituacaoPrazo.CALIBRAR, null, null, 0, 10, admin);

        assertThat(calibrarA.data()).extracting("tag").containsExactly("DYN-A");
        assertThat(calibrarB.data()).isEmpty();

        var mon = monitorService.executarMonitoramento();
        assertThat(mon.agendamentosCriadosAutomaticos()).isEqualTo(1);
        assertThat(outboxRepository.findAll()).anyMatch(e -> "CalibrationDueDetected".equals(e.getEventType())
            && e.getPayloadJson().contains("DYN-A"));
    }

    private InstrumentoSnapshot saveInstrument(UUID filialId, UUID vendorId, String tag, LocalDate proxima) {
        InstrumentoSnapshot s = new InstrumentoSnapshot();
        s.setId(UUID.randomUUID());
        s.setFilialId(filialId);
        s.setDepartamentoId(UUID.randomUUID());
        s.setDepartamentoNome("UTILIDADES");
        s.setTerceirizadaPadraoId(vendorId);
        s.setTag(tag);
        s.setNome("Instrumento " + tag);
        s.setPeriodicidadeDias(180);
        s.setAgendamentoAutomatico(true);
        s.setAtivo(true);
        s.setDataProximaCalibracao(proxima);
        s.setUpdatedAt(Instant.now());
        return instrumentoRepository.saveAndFlush(s);
    }
}
