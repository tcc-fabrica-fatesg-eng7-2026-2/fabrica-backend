package com.fabrica.integration.service;

import com.fabrica.integration.client.MetrikaApiClient;
import com.fabrica.integration.client.MetrikaCalibrationStatus;
import com.fabrica.integration.client.MetrikaClientException;
import com.fabrica.integration.domain.IntegracaoCalibracao;
import com.fabrica.integration.domain.LogIntegracao;
import com.fabrica.integration.domain.StatusIntegracao;
import com.fabrica.integration.domain.TipoOperacaoIntegracao;
import com.fabrica.integration.dto.SincronizacaoResumoResponse;
import com.fabrica.integration.messaging.IntegrationEnvelope;
import com.fabrica.integration.messaging.IntegrationMessage;
import com.fabrica.integration.messaging.IntegrationTopic;
import com.fabrica.integration.repository.IntegracaoCalibracaoRepository;
import com.fabrica.integration.repository.LogIntegracaoRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class CertificatePollingService {

    private enum PollOutcome {
        COLLECTED,
        PENDING,
        ERROR
    }

    private final IntegracaoCalibracaoRepository integracaoRepository;
    private final LogIntegracaoRepository logRepository;
    private final MetrikaApiClient metrikaApiClient;
    private final ApplicationEventPublisher eventPublisher;
    private final TransactionTemplate requiresNewTx;
    private final boolean pollingEnabled;

    public CertificatePollingService(
        IntegracaoCalibracaoRepository integracaoRepository,
        LogIntegracaoRepository logRepository,
        MetrikaApiClient metrikaApiClient,
        ApplicationEventPublisher eventPublisher,
        PlatformTransactionManager transactionManager,
        @Value("${integration.polling.enabled:true}") boolean pollingEnabled
    ) {
        this.integracaoRepository = integracaoRepository;
        this.logRepository = logRepository;
        this.metrikaApiClient = metrikaApiClient;
        this.eventPublisher = eventPublisher;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.pollingEnabled = pollingEnabled;
    }

    @Scheduled(cron = "${integration.polling.cron:0 */15 * * * *}")
    public void scheduledSync() {
        if (!pollingEnabled) {
            return;
        }
        sincronizarCertificados();
    }

    public SincronizacaoResumoResponse sincronizarCertificados() {
        List<IntegracaoCalibracao> abertas = integracaoRepository.findByStatusOrderByCreatedAtAsc(StatusIntegracao.AGENDADA);
        int consultadas = abertas.size();
        int coletados = 0;
        int pendentes = 0;
        int erros = 0;

        for (IntegracaoCalibracao item : abertas) {
            PollOutcome outcome = processItemIsolated(item.getId());
            switch (outcome) {
                case COLLECTED -> coletados++;
                case PENDING -> pendentes++;
                case ERROR -> erros++;
            }
        }

        return new SincronizacaoResumoResponse(consultadas, coletados, pendentes, erros, Instant.now());
    }

    private PollOutcome processItemIsolated(UUID integracaoId) {
        try {
            return requiresNewTx.execute(status -> {
                IntegracaoCalibracao item = integracaoRepository.findById(integracaoId).orElse(null);
                if (item == null || item.getStatus() != StatusIntegracao.AGENDADA) {
                    return PollOutcome.PENDING;
                }
                if (item.getExternalCalibrationId() == null || item.getExternalCalibrationId().isBlank()) {
                    recordLog(
                        item.getFilialId(),
                        item.getAgendamentoId(),
                        TipoOperacaoIntegracao.POLLING_ERROR,
                        false,
                        null,
                        "Integração sem externalCalibrationId para consulta no Metrika."
                    );
                    return PollOutcome.ERROR;
                }

                Instant now = Instant.now();
                item.setUltimaConsultaEm(now);

                try {
                    MetrikaCalibrationStatus external = metrikaApiClient.fetchCalibrationStatus(item.getExternalCalibrationId());
                    if (external.hasValidCertificate()) {
                        item.setStatus(StatusIntegracao.CERTIFICADO_COLETADO);
                        item.setNumeroCertificadoColetado(external.numeroCertificado());
                        item.setColetadoEm(now);
                        item.setUltimoErro(null);
                        integracaoRepository.saveAndFlush(item);

                        recordLog(
                            item.getFilialId(),
                            item.getAgendamentoId(),
                            TipoOperacaoIntegracao.CERTIFICATE_COLLECTED,
                            true,
                            200,
                            "Certificado " + external.numeroCertificado()
                                + " coletado da calibração externa " + item.getExternalCalibrationId() + "."
                        );

                        Map<String, Object> payload = new LinkedHashMap<>();
                        payload.put("agendamentoId", item.getAgendamentoId());
                        payload.put("filialId", item.getFilialId());
                        payload.put("instrumentoId", item.getInstrumentoId());
                        payload.put("externalCalibrationId", item.getExternalCalibrationId());
                        payload.put("externalEquipmentId", item.getExternalEquipmentId());
                        payload.put("numeroCertificado", external.numeroCertificado());
                        payload.put("dataCalibracao", external.dataCalibracao() != null ? external.dataCalibracao().toString() : null);
                        payload.put("dataEmissaoCertificado", external.dataEmissaoCertificado() != null ? external.dataEmissaoCertificado().toString() : null);
                        payload.put("conformidadeExterna", external.conformidadeExterna());
                        payload.put("urlPdfExterno", external.urlPdfExterno());

                        eventPublisher.publishEvent(new IntegrationMessage(
                            IntegrationTopic.INTEGRATION_EVENTS,
                            item.getAgendamentoId().toString(),
                            IntegrationEnvelope.of("CertificateCollected", item.getAgendamentoId().toString(), payload)
                        ));
                        return PollOutcome.COLLECTED;
                    }

                    integracaoRepository.saveAndFlush(item);
                    String detail = external.situacao() == 99
                        ? "Calibração externa " + item.getExternalCalibrationId()
                            + " finalizada (situacao=99), porém sem número de certificado preenchido; mantida em AGENDADA."
                        : "Calibração externa " + item.getExternalCalibrationId()
                            + " ainda em andamento (situacao=" + external.situacao() + ").";
                    recordLog(item.getFilialId(), item.getAgendamentoId(), TipoOperacaoIntegracao.POLLING_CHECK, true, 200, detail);
                    return PollOutcome.PENDING;
                } catch (Exception ex) {
                    Integer code = (ex instanceof MetrikaClientException mce) ? mce.getExternalStatusCode() : 500;
                    String sanitized = metrikaApiClient.sanitize(ex.getMessage());
                    item.setUltimoErro(sanitized);
                    integracaoRepository.saveAndFlush(item);

                    recordLog(
                        item.getFilialId(),
                        item.getAgendamentoId(),
                        TipoOperacaoIntegracao.POLLING_ERROR,
                        false,
                        code,
                        "Erro isolado ao consultar calibração externa " + item.getExternalCalibrationId() + ": " + sanitized
                    );
                    return PollOutcome.ERROR;
                }
            });
        } catch (Exception ex) {
            return PollOutcome.ERROR;
        }
    }

    private void recordLog(
        UUID filialId,
        UUID agendamentoId,
        TipoOperacaoIntegracao tipo,
        boolean sucesso,
        Integer statusCode,
        String mensagem
    ) {
        LogIntegracao log = new LogIntegracao();
        log.setFilialId(filialId);
        log.setAgendamentoId(agendamentoId);
        log.setTipoOperacao(tipo);
        log.setSucesso(sucesso);
        log.setCodigoStatusExterno(statusCode);
        log.setMensagem(metrikaApiClient.sanitize(mensagem));
        logRepository.saveAndFlush(log);
    }
}
