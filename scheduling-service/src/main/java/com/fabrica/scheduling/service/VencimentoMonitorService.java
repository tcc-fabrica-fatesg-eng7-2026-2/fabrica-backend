package com.fabrica.scheduling.service;

import com.fabrica.scheduling.domain.AgendamentoCalibracao;
import com.fabrica.scheduling.domain.InstrumentoSnapshot;
import com.fabrica.scheduling.domain.StatusAgendamento;
import com.fabrica.scheduling.domain.TerceirizadaSnapshot;
import com.fabrica.scheduling.domain.TipoOrigemAgendamento;
import com.fabrica.scheduling.dto.MonitoramentoExecucaoResponse;
import com.fabrica.scheduling.repository.AgendamentoCalibracaoRepository;
import com.fabrica.scheduling.repository.InstrumentoSnapshotRepository;
import com.fabrica.scheduling.repository.TerceirizadaSnapshotRepository;
import io.micrometer.core.instrument.MeterRegistry;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

@Service
public class VencimentoMonitorService {

    private static final Logger log = LoggerFactory.getLogger(VencimentoMonitorService.class);

    private final InstrumentoSnapshotRepository instrumentoRepository;
    private final TerceirizadaSnapshotRepository terceirizadaRepository;
    private final AgendamentoCalibracaoRepository agendamentoRepository;
    private final AgendamentoService agendamentoService;
    private final MeterRegistry meterRegistry;
    private final int diasAntecedencia;
    private final boolean monitorEnabled;

    public VencimentoMonitorService(
        InstrumentoSnapshotRepository instrumentoRepository,
        TerceirizadaSnapshotRepository terceirizadaRepository,
        AgendamentoCalibracaoRepository agendamentoRepository,
        AgendamentoService agendamentoService,
        MeterRegistry meterRegistry,
        @Value("${scheduling.monitor.dias-antecedencia:30}") int diasAntecedencia,
        @Value("${scheduling.monitor.enabled:true}") boolean monitorEnabled
    ) {
        this.instrumentoRepository = instrumentoRepository;
        this.terceirizadaRepository = terceirizadaRepository;
        this.agendamentoRepository = agendamentoRepository;
        this.agendamentoService = agendamentoService;
        this.meterRegistry = meterRegistry;
        this.diasAntecedencia = diasAntecedencia;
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
        LocalDate limite = LocalDate.now().plusDays(diasAntecedencia);
        List<InstrumentoSnapshot> candidatos = instrumentoRepository
            .findByAtivoTrueAndDataProximaCalibracaoLessThanEqual(limite);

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
                agendamentoRepository.saveAndFlush(ag);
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
}
