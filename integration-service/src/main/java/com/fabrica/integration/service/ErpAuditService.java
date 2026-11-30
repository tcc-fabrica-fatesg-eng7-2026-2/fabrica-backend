package com.fabrica.integration.service;

import com.fabrica.integration.domain.EventoProcessado;
import com.fabrica.integration.domain.LogIntegracao;
import com.fabrica.integration.domain.TipoOperacaoIntegracao;
import com.fabrica.integration.repository.EventoProcessadoRepository;
import com.fabrica.integration.repository.LogIntegracaoRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Service
public class ErpAuditService {

    private final LogIntegracaoRepository logRepository;
    private final EventoProcessadoRepository eventoProcessadoRepository;

    public ErpAuditService(
        LogIntegracaoRepository logRepository,
        EventoProcessadoRepository eventoProcessadoRepository
    ) {
        this.logRepository = logRepository;
        this.eventoProcessadoRepository = eventoProcessadoRepository;
    }

    @Transactional
    public void registerCalibrationConcluded(UUID eventId, JsonNode payload) {
        if (eventId != null && eventoProcessadoRepository.existsById(eventId)) {
            return;
        }

        UUID filialId = UUID.fromString(payload.get("filialId").asText());
        UUID agendamentoId = UUID.fromString(payload.get("agendamentoId").asText());
        String tag = textOrDefault(payload, "instrumentoTag", "N/A");
        String numeroCert = textOrDefault(payload, "numeroCertificado", "N/A");
        String statusValidacao = textOrDefault(payload, "statusValidacao", "N/A");
        String validadoPor = textOrDefault(payload, "validadoPorNome", "N/A");

        LogIntegracao log = new LogIntegracao();
        log.setFilialId(filialId);
        log.setAgendamentoId(agendamentoId);
        log.setTipoOperacao(TipoOperacaoIntegracao.ERP_EXPORT_AUDIT);
        log.setSucesso(true);
        log.setCodigoStatusExterno(null);
        log.setMensagem(
            "Prontuário de conclusão registrado para futura exportação ERP [PENDENTE_ERP_V2]: "
                + "tag=" + tag
                + ", certificado=" + numeroCert
                + ", validacao=" + statusValidacao
                + ", responsavel=" + validadoPor + "."
        );
        logRepository.saveAndFlush(log);

        if (eventId != null) {
            eventoProcessadoRepository.saveAndFlush(new EventoProcessado(eventId, "CalibrationConcluded", Instant.now()));
        }
    }

    private String textOrDefault(JsonNode node, String field, String fallback) {
        if (node == null || !node.has(field) || node.get(field).isNull()) {
            return fallback;
        }
        String text = node.get(field).asText();
        return text.isBlank() ? fallback : text;
    }
}
