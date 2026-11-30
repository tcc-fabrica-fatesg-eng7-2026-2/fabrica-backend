package com.fabrica.integration.service;

import com.fabrica.integration.client.MetrikaApiClient;
import com.fabrica.integration.client.MetrikaClientException;
import com.fabrica.integration.domain.EventoProcessado;
import com.fabrica.integration.domain.IntegracaoCalibracao;
import com.fabrica.integration.domain.LogIntegracao;
import com.fabrica.integration.domain.MapeamentoEquipamentoExterno;
import com.fabrica.integration.domain.StatusIntegracao;
import com.fabrica.integration.domain.TipoOperacaoIntegracao;
import com.fabrica.integration.exception.AccessScopeDeniedException;
import com.fabrica.integration.exception.CertificateNotAvailableException;
import com.fabrica.integration.exception.ResourceNotFoundException;
import com.fabrica.integration.messaging.IntegrationEnvelope;
import com.fabrica.integration.messaging.IntegrationMessage;
import com.fabrica.integration.messaging.IntegrationTopic;
import com.fabrica.integration.repository.EventoProcessadoRepository;
import com.fabrica.integration.repository.IntegracaoCalibracaoRepository;
import com.fabrica.integration.repository.LogIntegracaoRepository;
import com.fabrica.integration.repository.MapeamentoEquipamentoExternoRepository;
import com.fabrica.integration.security.AuthenticatedActor;
import com.fasterxml.jackson.databind.JsonNode;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class CalibrationBookingService {

    private static final Logger log = LoggerFactory.getLogger(CalibrationBookingService.class);

    private final IntegracaoCalibracaoRepository integracaoRepository;
    private final MapeamentoEquipamentoExternoRepository mapeamentoRepository;
    private final LogIntegracaoRepository logRepository;
    private final EventoProcessadoRepository eventoProcessadoRepository;
    private final MetrikaApiClient metrikaApiClient;
    private final ApplicationEventPublisher eventPublisher;
    private final MeterRegistry meterRegistry;

    public CalibrationBookingService(
        IntegracaoCalibracaoRepository integracaoRepository,
        MapeamentoEquipamentoExternoRepository mapeamentoRepository,
        LogIntegracaoRepository logRepository,
        EventoProcessadoRepository eventoProcessadoRepository,
        MetrikaApiClient metrikaApiClient,
        ApplicationEventPublisher eventPublisher,
        MeterRegistry meterRegistry
    ) {
        this.integracaoRepository = integracaoRepository;
        this.mapeamentoRepository = mapeamentoRepository;
        this.logRepository = logRepository;
        this.eventoProcessadoRepository = eventoProcessadoRepository;
        this.metrikaApiClient = metrikaApiClient;
        this.eventPublisher = eventPublisher;
        this.meterRegistry = meterRegistry;
    }

    @Transactional
    public void processBookCommand(UUID eventId, String correlationId, JsonNode payload) {
        if (eventId != null && eventoProcessadoRepository.existsById(eventId)) {
            return;
        }

        UUID agendamentoId = UUID.fromString(payload.get("agendamentoId").asText());
        UUID filialId = UUID.fromString(payload.get("filialId").asText());
        UUID instrumentoId = UUID.fromString(payload.get("instrumentoId").asText());
        String tag = textOrDefault(payload, "instrumentoTag", "TAG-" + instrumentoId.toString().substring(0, 8));
        String localizacao = textOrDefault(payload, "localizacao", "PLANTA");
        Integer periodicidadeDias = payload.has("periodicidadeDias") && !payload.get("periodicidadeDias").isNull()
            ? payload.get("periodicidadeDias").asInt()
            : 365;
        String codigoExterno = textOrNull(payload, "terceirizadaCodigoExterno");
        LocalDate dataPrevista = parseDateOrToday(textOrNull(payload, "dataPrevista"));

        Optional<IntegracaoCalibracao> existingOpt = integracaoRepository.findByAgendamentoId(agendamentoId);
        if (existingOpt.isPresent()) {
            StatusIntegracao st = existingOpt.get().getStatus();
            if (st == StatusIntegracao.AGENDADA || st == StatusIntegracao.CERTIFICADO_COLETADO) {
                meterRegistry.counter("fabrica.integration.bookings", "outcome", "duplicate").increment();
                markEventProcessed(eventId, "BookExternalCalibrationCommand");
                return;
            }
        }

        IntegracaoCalibracao integracao = existingOpt.orElseGet(() -> {
            IntegracaoCalibracao novo = new IntegracaoCalibracao();
            novo.setAgendamentoId(agendamentoId);
            novo.setFilialId(filialId);
            novo.setInstrumentoId(instrumentoId);
            novo.setInstrumentoTag(tag);
            novo.setStatus(StatusIntegracao.PENDENTE);
            novo.setTentativas(0);
            return novo;
        });

        integracao.setInstrumentoTag(tag);
        integracao.setTentativas(integracao.getTentativas() + 1);
        integracao = integracaoRepository.saveAndFlush(integracao);

        try {
            String externalEquipmentId = resolveExternalEquipment(
                instrumentoId, filialId, tag, localizacao, periodicidadeDias, codigoExterno
            );
            String externalCalibrationId = metrikaApiClient.openCalibration(
                externalEquipmentId, dataPrevista, localizacao, agendamentoId.toString()
            );

            integracao.setExternalEquipmentId(externalEquipmentId);
            integracao.setExternalCalibrationId(externalCalibrationId);
            integracao.setStatus(StatusIntegracao.AGENDADA);
            integracao.setUltimoErro(null);
            integracaoRepository.saveAndFlush(integracao);

            recordLog(
                filialId,
                agendamentoId,
                TipoOperacaoIntegracao.BOOKING_SENT,
                true,
                201,
                "Calibração externa aberta no Metrika (equipamento=" + externalEquipmentId
                    + ", calibracao=" + externalCalibrationId + ", tentativa=" + integracao.getTentativas() + ")."
            );

            Map<String, Object> outPayload = new LinkedHashMap<>();
            outPayload.put("agendamentoId", agendamentoId);
            outPayload.put("filialId", filialId);
            outPayload.put("instrumentoId", instrumentoId);
            outPayload.put("externalEquipmentId", externalEquipmentId);
            outPayload.put("externalCalibrationId", externalCalibrationId);

            eventPublisher.publishEvent(new IntegrationMessage(
                IntegrationTopic.INTEGRATION_EVENTS,
                agendamentoId.toString(),
                IntegrationEnvelope.of("BookingSucceeded", correlationId, outPayload)
            ));
            meterRegistry.counter("fabrica.integration.bookings", "outcome", "succeeded").increment();
        } catch (Exception ex) {
            Integer statusCode = (ex instanceof MetrikaClientException mce) ? mce.getExternalStatusCode() : 500;
            String sanitizedError = metrikaApiClient.sanitize(ex.getMessage());

            integracao.setStatus(StatusIntegracao.FALHA_ENVIO);
            integracao.setUltimoErro(sanitizedError);
            integracaoRepository.saveAndFlush(integracao);

            recordLog(
                filialId,
                agendamentoId,
                TipoOperacaoIntegracao.BOOKING_FAILED,
                false,
                statusCode,
                "Falha ao abrir calibração externa (tentativa=" + integracao.getTentativas() + "): " + sanitizedError
            );
            log.error(
                "Falha definitiva ao abrir calibração externa no Metrika (agendamentoId={}, tag={}, tentativa={}, httpStatus={}): {}",
                agendamentoId, tag, integracao.getTentativas(), statusCode, sanitizedError
            );

            meterRegistry.counter("fabrica.integration.bookings", "outcome", "failed").increment();
            meterRegistry.counter("fabrica.integration.dlq.messages", "reason", classifyFailureReason(statusCode, sanitizedError)).increment();

            Map<String, Object> failPayload = new LinkedHashMap<>();
            failPayload.put("agendamentoId", agendamentoId);
            failPayload.put("filialId", filialId);
            failPayload.put("instrumentoId", instrumentoId);
            failPayload.put("motivoFalha", sanitizedError);

            eventPublisher.publishEvent(new IntegrationMessage(
                IntegrationTopic.INTEGRATION_EVENTS,
                agendamentoId.toString(),
                IntegrationEnvelope.of("BookingFailed", correlationId, failPayload)
            ));
            eventPublisher.publishEvent(new IntegrationMessage(
                IntegrationTopic.INTEGRATION_DLQ,
                agendamentoId.toString(),
                IntegrationEnvelope.of("BookingDeadLetter", correlationId, failPayload)
            ));
        }

        markEventProcessed(eventId, "BookExternalCalibrationCommand");
    }

    public record CertificatePdfDownload(byte[] content, String filename) {
    }

    @Transactional
    public CertificatePdfDownload downloadCertificatePdf(UUID agendamentoId, AuthenticatedActor actor) {
        IntegracaoCalibracao integracao = integracaoRepository.findByAgendamentoId(agendamentoId)
            .orElseThrow(() -> new ResourceNotFoundException("Integração de calibração não encontrada para o agendamento informado."));
        if (!actor.canAccessFilial(integracao.getFilialId())) {
            throw new AccessScopeDeniedException("Download de certificado fora da filial autorizada.");
        }
        if (integracao.getExternalCalibrationId() == null || integracao.getExternalCalibrationId().isBlank()
            || integracao.getStatus() != StatusIntegracao.CERTIFICADO_COLETADO) {
            throw new CertificateNotAvailableException("Certificado PDF ainda não disponível para este agendamento.");
        }

        byte[] content = metrikaApiClient.downloadCertificatePdf(integracao.getExternalCalibrationId());
        String certNumber = integracao.getNumeroCertificadoColetado() != null && !integracao.getNumeroCertificadoColetado().isBlank()
            ? integracao.getNumeroCertificadoColetado()
            : integracao.getExternalCalibrationId();
        String safeFile = "certificado-" + certNumber.replaceAll("[^a-zA-Z0-9._-]", "_") + ".pdf";

        recordLog(
            integracao.getFilialId(),
            agendamentoId,
            TipoOperacaoIntegracao.PDF_DOWNLOADED,
            true,
            200,
            "Download autenticado do PDF do certificado (" + safeFile + ") realizado via proxy."
        );
        return new CertificatePdfDownload(content, safeFile);
    }

    @Transactional
    public void handleCancelCommand(UUID eventId, String correlationId, JsonNode payload) {
        if (eventId != null && eventoProcessadoRepository.existsById(eventId)) {
            return;
        }

        UUID agendamentoId = UUID.fromString(payload.get("agendamentoId").asText());
        UUID filialId = UUID.fromString(payload.get("filialId").asText());
        UUID instrumentoId = UUID.fromString(payload.get("instrumentoId").asText());
        String motivo = textOrDefault(payload, "motivo", "Cancelado pelo agendamento interno.");
        String payloadExtId = textOrNull(payload, "externalCalibrationId");

        Optional<IntegracaoCalibracao> existingOpt = integracaoRepository.findByAgendamentoId(agendamentoId);
        if (existingOpt.isPresent() && existingOpt.get().getStatus() == StatusIntegracao.CANCELADA) {
            markEventProcessed(eventId, "CancelExternalCalibrationCommand");
            return;
        }

        String extCalId = existingOpt.map(IntegracaoCalibracao::getExternalCalibrationId).orElse(payloadExtId);
        if (extCalId != null && !extCalId.isBlank()) {
            metrikaApiClient.cancelCalibration(extCalId);
        }

        if (existingOpt.isPresent()) {
            IntegracaoCalibracao integracao = existingOpt.get();
            integracao.setStatus(StatusIntegracao.CANCELADA);
            integracao.setUltimoErro(null);
            integracaoRepository.saveAndFlush(integracao);
        }

        recordLog(
            filialId,
            agendamentoId,
            TipoOperacaoIntegracao.BOOKING_CANCELLED,
            true,
            204,
            "Calibração externa cancelada (externalCalibrationId=" + extCalId + "): " + motivo
        );

        Map<String, Object> outPayload = new LinkedHashMap<>();
        outPayload.put("agendamentoId", agendamentoId);
        outPayload.put("filialId", filialId);
        outPayload.put("instrumentoId", instrumentoId);
        outPayload.put("externalCalibrationId", extCalId);
        outPayload.put("motivo", motivo);

        eventPublisher.publishEvent(new IntegrationMessage(
            IntegrationTopic.INTEGRATION_EVENTS,
            agendamentoId.toString(),
            IntegrationEnvelope.of("BookingCancelled", correlationId, outPayload)
        ));

        markEventProcessed(eventId, "CancelExternalCalibrationCommand");
    }

    private String resolveExternalEquipment(
        UUID instrumentoId,
        UUID filialId,
        String tag,
        String localizacao,
        Integer periodicidadeDias,
        String codigoExterno
    ) {
        Optional<MapeamentoEquipamentoExterno> cached = mapeamentoRepository.findById(instrumentoId);
        if (cached.isPresent()) {
            return cached.get().getExternalEquipmentId();
        }

        String externalId = metrikaApiClient.findEquipmentIdByTag(tag)
            .orElseGet(() -> metrikaApiClient.createEquipment(tag, localizacao, periodicidadeDias, codigoExterno));

        mapeamentoRepository.saveAndFlush(
            new MapeamentoEquipamentoExterno(instrumentoId, filialId, tag, externalId)
        );
        return externalId;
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

    private void markEventProcessed(UUID eventId, String eventType) {
        if (eventId != null && !eventoProcessadoRepository.existsById(eventId)) {
            eventoProcessadoRepository.saveAndFlush(new EventoProcessado(eventId, eventType, Instant.now()));
        }
    }

    private String textOrNull(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) {
            return null;
        }
        String text = node.get(field).asText();
        return text.isBlank() ? null : text;
    }

    private String textOrDefault(JsonNode node, String field, String fallback) {
        String val = textOrNull(node, field);
        return val != null ? val : fallback;
    }

    private LocalDate parseDateOrToday(String value) {
        if (value == null || value.isBlank()) {
            return LocalDate.now();
        }
        return LocalDate.parse(value.length() >= 10 ? value.substring(0, 10) : value);
    }

    private String classifyFailureReason(Integer statusCode, String message) {
        if (message != null && message.toLowerCase().contains("timeout")) {
            return "timeout";
        }
        if (statusCode != null && statusCode >= 500) {
            return "http_5xx";
        }
        if (statusCode != null && statusCode >= 400) {
            return "http_4xx";
        }
        return "unknown";
    }
}
