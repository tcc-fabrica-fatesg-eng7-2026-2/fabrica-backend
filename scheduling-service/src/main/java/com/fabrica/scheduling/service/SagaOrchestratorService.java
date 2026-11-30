package com.fabrica.scheduling.service;

import com.fabrica.scheduling.domain.AgendamentoCalibracao;
import com.fabrica.scheduling.domain.CertificadoCalibracao;
import com.fabrica.scheduling.domain.EventoProcessado;
import com.fabrica.scheduling.domain.InstrumentoSnapshot;
import com.fabrica.scheduling.domain.StatusAgendamento;
import com.fabrica.scheduling.domain.StatusValidacaoCertificado;
import com.fabrica.scheduling.repository.AgendamentoCalibracaoRepository;
import com.fabrica.scheduling.repository.CertificadoCalibracaoRepository;
import com.fabrica.scheduling.repository.EventoProcessadoRepository;
import com.fabrica.scheduling.repository.InstrumentoSnapshotRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Service
public class SagaOrchestratorService {

    private final AgendamentoCalibracaoRepository agendamentoRepository;
    private final CertificadoCalibracaoRepository certificadoRepository;
    private final InstrumentoSnapshotRepository instrumentoRepository;
    private final EventoProcessadoRepository eventoProcessadoRepository;

    public SagaOrchestratorService(
        AgendamentoCalibracaoRepository agendamentoRepository,
        CertificadoCalibracaoRepository certificadoRepository,
        InstrumentoSnapshotRepository instrumentoRepository,
        EventoProcessadoRepository eventoProcessadoRepository
    ) {
        this.agendamentoRepository = agendamentoRepository;
        this.certificadoRepository = certificadoRepository;
        this.instrumentoRepository = instrumentoRepository;
        this.eventoProcessadoRepository = eventoProcessadoRepository;
    }

    @Transactional
    public void handleIntegrationEvent(UUID eventId, String eventType, JsonNode payload) {
        if (eventId != null && eventoProcessadoRepository.existsById(eventId)) {
            return;
        }

        UUID agendamentoId = UUID.fromString(payload.get("agendamentoId").asText());
        AgendamentoCalibracao ag = agendamentoRepository.findById(agendamentoId).orElse(null);
        if (ag == null) {
            return;
        }

        switch (eventType) {
            case "BookingSucceeded" -> {
                if (ag.getStatus() == StatusAgendamento.SOLICITACAO_ENVIADA) {
                    ag.setExternalCalibrationId(textOrNull(payload, "externalCalibrationId"));
                    ag.setExternalEquipmentId(textOrNull(payload, "externalEquipmentId"));
                    ag.setMotivoFalha(null);
                    ag.setStatus(StatusAgendamento.AGENDADO_TERCEIRIZADA);
                    agendamentoRepository.saveAndFlush(ag);
                }
            }
            case "BookingFailed" -> {
                if (ag.getStatus() == StatusAgendamento.SOLICITACAO_ENVIADA) {
                    ag.setMotivoFalha(textOrNull(payload, "motivoFalha"));
                    ag.setStatus(StatusAgendamento.FALHA_INTEGRACAO);
                    agendamentoRepository.saveAndFlush(ag);
                }
            }
            case "CertificateCollected" -> handleCertificateCollected(ag, payload);
            default -> {
                return;
            }
        }

        if (eventId != null) {
            eventoProcessadoRepository.saveAndFlush(new EventoProcessado(eventId, eventType, Instant.now()));
        }
    }

    private void handleCertificateCollected(AgendamentoCalibracao ag, JsonNode payload) {
        if (certificadoRepository.existsByAgendamentoId(ag.getId())) {
            return;
        }
        String numeroCert = textOrNull(payload, "numeroCertificado");
        String dataCalStr = textOrNull(payload, "dataCalibracao");
        if (numeroCert == null || dataCalStr == null) {
            return;
        }

        LocalDate dataCalibracao = LocalDate.parse(dataCalStr);
        String dataEmissaoStr = textOrNull(payload, "dataEmissaoCertificado");
        LocalDate dataEmissao = dataEmissaoStr != null ? LocalDate.parse(dataEmissaoStr) : dataCalibracao;

        InstrumentoSnapshot snap = instrumentoRepository.findById(ag.getInstrumentoId()).orElse(null);
        String certAnterior = snap != null ? snap.getUltimoNumeroCertificado() : null;
        if (certAnterior == null) {
            certAnterior = certificadoRepository.findFirstByInstrumentoIdOrderByCreatedAtDesc(ag.getInstrumentoId())
                .map(CertificadoCalibracao::getNumeroCertificado)
                .orElse(null);
        }

        CertificadoCalibracao cert = new CertificadoCalibracao();
        cert.setFilialId(ag.getFilialId());
        cert.setAgendamentoId(ag.getId());
        cert.setInstrumentoId(ag.getInstrumentoId());
        cert.setNumeroCertificado(numeroCert);
        cert.setNumeroCertificadoAnterior(certAnterior);
        cert.setDataCalibracao(dataCalibracao);
        cert.setDataEmissaoCertificado(dataEmissao);
        cert.setConformidadeExterna(textOrNull(payload, "conformidadeExterna"));
        cert.setUrlPdfExterno(textOrNull(payload, "urlPdfExterno"));
        cert.setUnidadeMedida(snap != null ? snap.getUnidadeMedida() : null);
        cert.setStatusValidacao(StatusValidacaoCertificado.AGUARDANDO_VALIDACAO);
        certificadoRepository.saveAndFlush(cert);

        if (snap != null) {
            int periodicidade = snap.getPeriodicidadeDias() != null ? snap.getPeriodicidadeDias() : 365;
            snap.setDataUltimaCalibracao(dataCalibracao);
            snap.setDataProximaCalibracao(dataCalibracao.plusDays(periodicidade));
            snap.setUltimoNumeroCertificado(numeroCert);
            snap.setUpdatedAt(Instant.now());
            instrumentoRepository.saveAndFlush(snap);
        }

        ag.setStatus(StatusAgendamento.AGUARDANDO_VALIDACAO);
        agendamentoRepository.saveAndFlush(ag);
    }

    private String textOrNull(JsonNode node, String field) {
        return node.has(field) && !node.get(field).isNull() ? node.get(field).asText() : null;
    }
}
