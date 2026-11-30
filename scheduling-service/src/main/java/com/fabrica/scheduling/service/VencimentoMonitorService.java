package com.fabrica.scheduling.service;

import com.fabrica.scheduling.domain.AgendamentoCalibracao;
import com.fabrica.scheduling.domain.InstrumentoSnapshot;
import com.fabrica.scheduling.domain.StatusAgendamento;
import com.fabrica.scheduling.domain.TerceirizadaSnapshot;
import com.fabrica.scheduling.domain.TipoOrigemAgendamento;
import com.fabrica.scheduling.dto.MonitoramentoExecucaoResponse;
import com.fabrica.scheduling.messaging.SagaEnvelope;
import com.fabrica.scheduling.messaging.SagaMessage;
import com.fabrica.scheduling.messaging.SchedulingTopic;
import com.fabrica.scheduling.repository.AgendamentoCalibracaoRepository;
import com.fabrica.scheduling.repository.InstrumentoSnapshotRepository;
import com.fabrica.scheduling.repository.TerceirizadaSnapshotRepository;
import io.micrometer.core.instrument.MeterRegistry;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class VencimentoMonitorService {

    private static final Logger log = LoggerFactory.getLogger(VencimentoMonitorService.class);

    private final InstrumentoSnapshotRepository instrumentoRepository;
    private final TerceirizadaSnapshotRepository terceirizadaRepository;
    private final AgendamentoCalibracaoRepository agendamentoRepository;
    private final AgendamentoService agendamentoService;
    private final ParametroSnapshotResolver parametroResolver;
    private final ApplicationEventPublisher eventPublisher;
    private final MeterRegistry meterRegistry;
    private final boolean monitorEnabled;

    public VencimentoMonitorService(
        InstrumentoSnapshotRepository instrumentoRepository,
        TerceirizadaSnapshotRepository terceirizadaRepository,
        AgendamentoCalibracaoRepository agendamentoRepository,
        AgendamentoService agendamentoService,
        ParametroSnapshotResolver parametroResolver,
        ApplicationEventPublisher eventPublisher,
        MeterRegistry meterRegistry,
        @Value("${scheduling.monitor.enabled:true}") boolean monitorEnabled
    ) {
        this.instrumentoRepository = instrumentoRepository;
        this.terceirizadaRepository = terceirizadaRepository;
        this.agendamentoRepository = agendamentoRepository;
        this.agendamentoService = agendamentoService;
        this.parametroResolver = parametroResolver;
        this.eventPublisher = eventPublisher;
        this.meterRegistry = meterRegistry;
        this.monitorEnabled = monitorEnabled;
    }

    @Scheduled(cron = "${scheduling.monitor.cron:0 0 6 * * *}")
    @SchedulerLock(name = "scheduling_vencimento_monitor", lockAtMostFor = "PT10M", lockAtLeastFor = "PT30S")
    public void executarAgendado() {
        if (!monitorEnabled) {
            return;
        }
        executarMonitoramento();
    }

    @Transactional
    public MonitoramentoExecucaoResponse executarMonitoramento() {
        LocalDate today = LocalDate.now();
        ParametroSnapshotResolver.DiasAntecedenciaWindow window = parametroResolver.loadDiasAntecedenciaWindow();
        LocalDate maxLimite = today.plusDays(window.maxDays());
        List<InstrumentoSnapshot> candidatos = instrumentoRepository
            .findByAtivoTrueAndDataProximaCalibracaoLessThanEqual(maxLimite).stream()
            .filter(inst -> inst.getDataProximaCalibracao() != null
                && !inst.getDataProximaCalibracao().isAfter(today.plusDays(window.forFilial(inst.getFilialId()))))
            .toList();

        int criadosAuto = 0;
        int criadosPendentes = 0;
        int ignorados = 0;

        for (InstrumentoSnapshot inst : candidatos) {
            boolean jaAberto = agendamentoRepository.existsByInstrumentoIdAndStatusNotIn(
                inst.getId(), AgendamentoService.TERMINAL_STATUSES
            );
            if (jaAberto) {
                ignorados++;
                continue;
            }

            boolean temTerceirizadaAtiva = inst.getTerceirizadaPadraoId() != null
                && terceirizadaRepository.findById(inst.getTerceirizadaPadraoId())
                    .map(TerceirizadaSnapshot::isAtivo)
                    .orElse(false);

            AgendamentoCalibracao ag = new AgendamentoCalibracao();
            ag.setFilialId(inst.getFilialId());
            ag.setInstrumentoId(inst.getId());
            ag.setTerceirizadaId(inst.getTerceirizadaPadraoId());
            ag.setTipoOrigem(TipoOrigemAgendamento.AUTOMATICO);
            ag.setDataPrevista(inst.getDataProximaCalibracao());

            if (inst.isAgendamentoAutomatico() && temTerceirizadaAtiva) {
                ag.setStatus(StatusAgendamento.SOLICITACAO_ENVIADA);
                AgendamentoCalibracao saved = agendamentoRepository.saveAndFlush(ag);
                agendamentoService.publishBookCommand(saved, inst);
                publishDueDetected(saved, inst);
                meterRegistry.counter(
                    "fabrica.calibration.bookings.dispatched",
                    "origin", TipoOrigemAgendamento.AUTOMATICO.name(),
                    "status", StatusAgendamento.SOLICITACAO_ENVIADA.name()
                ).increment();
                criadosAuto++;
            } else {
                ag.setStatus(StatusAgendamento.PENDENTE_APROVACAO);
                if (inst.isAgendamentoAutomatico() && !temTerceirizadaAtiva) {
                    ag.setObservacao("Fallback para aprovação manual: empresa terceirizada padrão ausente ou inativa.");
                }
                AgendamentoCalibracao saved = agendamentoRepository.saveAndFlush(ag);
                publishDueDetected(saved, inst);
                meterRegistry.counter(
                    "fabrica.calibration.bookings.dispatched",
                    "origin", TipoOrigemAgendamento.AUTOMATICO.name(),
                    "status", StatusAgendamento.PENDENTE_APROVACAO.name()
                ).increment();
                criadosPendentes++;
            }
        }

        meterRegistry.counter("fabrica.calibration.monitor.runs", "outcome", "success").increment();
        return new MonitoramentoExecucaoResponse(
            candidatos.size(),
            criadosAuto,
            criadosPendentes,
            ignorados,
            Instant.now()
        );
    }

    private void publishDueDetected(AgendamentoCalibracao ag, InstrumentoSnapshot inst) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("agendamentoId", ag.getId());
        payload.put("filialId", ag.getFilialId());
        payload.put("instrumentoId", ag.getInstrumentoId());
        payload.put("instrumentoTag", inst.getTag());
        payload.put("instrumentoNome", inst.getNome());
        payload.put("status", ag.getStatus().name());
        payload.put("dataPrevista", ag.getDataPrevista() != null ? ag.getDataPrevista().toString() : null);
        payload.put("observacao", ag.getObservacao());

        eventPublisher.publishEvent(new SagaMessage(
            SchedulingTopic.CALIBRATION_EVENTS,
            ag.getId().toString(),
            SagaEnvelope.of("CalibrationDueDetected", payload)
        ));
    }
}
