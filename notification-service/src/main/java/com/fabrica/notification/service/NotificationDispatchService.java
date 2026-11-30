package com.fabrica.notification.service;

import com.fabrica.notification.client.EmailNotificationSender;
import com.fabrica.notification.client.WebhookNotificationSender;
import com.fabrica.notification.domain.CanalNotificacao;
import com.fabrica.notification.domain.CanalTipo;
import com.fabrica.notification.domain.DestinatarioSnapshot;
import com.fabrica.notification.domain.EventoProcessado;
import com.fabrica.notification.domain.Notificacao;
import com.fabrica.notification.domain.StatusNotificacao;
import com.fabrica.notification.domain.TipoCanalConfig;
import com.fabrica.notification.dto.CanalNotificacaoResponse;
import com.fabrica.notification.dto.NotificacaoResponse;
import com.fabrica.notification.exception.AccessScopeDeniedException;
import com.fabrica.notification.exception.BusinessRuleViolationException;
import com.fabrica.notification.exception.ResourceNotFoundException;
import com.fabrica.notification.repository.CanalNotificacaoRepository;
import com.fabrica.notification.repository.DestinatarioSnapshotRepository;
import com.fabrica.notification.repository.EventoProcessadoRepository;
import com.fabrica.notification.repository.NotificacaoRepository;
import com.fabrica.platform.dto.PageResponse;
import com.fabrica.platform.security.AuthenticatedActor;
import com.fasterxml.jackson.databind.JsonNode;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.persistence.criteria.Predicate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class NotificationDispatchService {

    private static final Logger log = LoggerFactory.getLogger(NotificationDispatchService.class);

    private final NotificacaoRepository notificacaoRepository;
    private final CanalNotificacaoRepository canalRepository;
    private final DestinatarioSnapshotRepository destinatarioRepository;
    private final EventoProcessadoRepository eventoProcessadoRepository;
    private final EmailNotificationSender emailSender;
    private final WebhookNotificationSender webhookSender;
    private final MeterRegistry meterRegistry;

    public NotificationDispatchService(
        NotificacaoRepository notificacaoRepository,
        CanalNotificacaoRepository canalRepository,
        DestinatarioSnapshotRepository destinatarioRepository,
        EventoProcessadoRepository eventoProcessadoRepository,
        EmailNotificationSender emailSender,
        WebhookNotificationSender webhookSender,
        MeterRegistry meterRegistry
    ) {
        this.notificacaoRepository = notificacaoRepository;
        this.canalRepository = canalRepository;
        this.destinatarioRepository = destinatarioRepository;
        this.eventoProcessadoRepository = eventoProcessadoRepository;
        this.emailSender = emailSender;
        this.webhookSender = webhookSender;
        this.meterRegistry = meterRegistry;
    }

    @Transactional
    public void handleDomainEvent(UUID eventId, String eventType, JsonNode payload) {
        if (eventId != null && eventoProcessadoRepository.existsById(eventId)) {
            return;
        }
        String filialStr = textOrNull(payload, "filialId");
        if (filialStr == null) {
            markProcessed(eventId, eventType);
            return;
        }
        UUID filialId = UUID.fromString(filialStr);
        String subject = buildSubject(eventType, payload);
        String body = buildBody(eventType, payload);

        Set<String> emailRecipients = new LinkedHashSet<>();
        List<DestinatarioSnapshot> users = destinatarioRepository.findByAtivoTrueAndFilialIdIn(
            List.of(filialId.toString(), AuthenticatedActor.GLOBAL_FILIAL_ID)
        );
        for (DestinatarioSnapshot user : users) {
            if (user.getEmail() != null && !user.getEmail().isBlank()) {
                emailRecipients.add(user.getEmail().trim());
            }
        }

        List<CanalNotificacao> channels = canalRepository.findByFilialIdAndAtivoTrue(filialId);
        for (CanalNotificacao channel : channels) {
            if (!channel.supportsEvent(eventType)) {
                continue;
            }
            if (channel.getTipo() == TipoCanalConfig.EMAIL_EXTRA) {
                emailRecipients.add(channel.getDestino().trim());
            }
        }

        for (String email : emailRecipients) {
            dispatchEmail(filialId, eventId, eventType, email, subject, body);
        }

        for (CanalNotificacao channel : channels) {
            if (channel.getTipo() == TipoCanalConfig.WEBHOOK && channel.supportsEvent(eventType)) {
                dispatchWebhook(filialId, eventId, eventType, channel, subject, body, payload);
            }
        }

        markProcessed(eventId, eventType);
    }

    @Transactional(readOnly = true)
    public PageResponse<NotificacaoResponse> list(
        UUID filialId,
        CanalTipo canal,
        StatusNotificacao status,
        String tipoEvento,
        int page,
        int size,
        AuthenticatedActor actor
    ) {
        UUID effectiveFilial = resolveFilialScope(filialId, actor);
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);

        Specification<Notificacao> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (effectiveFilial != null) {
                predicates.add(cb.equal(root.get("filialId"), effectiveFilial));
            }
            if (canal != null) {
                predicates.add(cb.equal(root.get("canal"), canal));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (tipoEvento != null && !tipoEvento.isBlank()) {
                predicates.add(cb.equal(root.get("tipoEvento"), tipoEvento.trim()));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<Notificacao> result = notificacaoRepository.findAll(
            spec,
            PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "createdAt"))
        );
        return PageResponse.from(result.map(NotificacaoResponse::from));
    }

    @Transactional
    public NotificacaoResponse resend(UUID id, AuthenticatedActor actor) {
        Notificacao notif = notificacaoRepository.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("Notificação não encontrada."));
        if (!actor.canAccessFilial(notif.getFilialId())) {
            throw new AccessScopeDeniedException("Reenvio de notificação fora da filial autorizada.");
        }
        if (notif.getStatus() != StatusNotificacao.FALHA) {
            throw new BusinessRuleViolationException("Somente notificações com status FALHA podem ser reenviadas.");
        }

        notif.setTentativas(notif.getTentativas() + 1);
        try {
            if (notif.getCanal() == CanalTipo.EMAIL) {
                emailSender.send(notif.getDestinatario(), notif.getAssunto(), notif.getCorpoResumo());
            } else {
                CanalNotificacao cfg = notif.getCanalConfigId() != null
                    ? canalRepository.findById(notif.getCanalConfigId()).orElse(null)
                    : null;
                String targetUrl = cfg != null ? cfg.getDestino() : notif.getDestinatario();
                String secret = cfg != null ? cfg.getSegredoHeader() : null;
                webhookSender.send(targetUrl, secret, buildWebhookPayload(
                    notif.getEventoOrigemId(), notif.getTipoEvento(), notif.getFilialId(),
                    notif.getAssunto(), notif.getCorpoResumo(), null
                ));
            }
            notif.setStatus(StatusNotificacao.ENVIADA);
            notif.setUltimoErro(null);
            notif.setEnviadoEm(Instant.now());
            recordMetric(notif.getCanal(), notif.getTipoEvento(), "success");
        } catch (Exception ex) {
            String sanitized = sanitizeError(ex.getMessage(), null);
            notif.setStatus(StatusNotificacao.FALHA);
            notif.setUltimoErro(sanitized);
            recordMetric(notif.getCanal(), notif.getTipoEvento(), "error");
            log.error("Falha ao reenviar notificação {} (canal={}): {}", id, notif.getCanal(), sanitized);
        }
        return NotificacaoResponse.from(notificacaoRepository.saveAndFlush(notif));
    }

    private void dispatchEmail(UUID filialId, UUID eventId, String eventType, String email, String subject, String body) {
        Notificacao notif = new Notificacao();
        notif.setFilialId(filialId);
        notif.setEventoOrigemId(eventId);
        notif.setTipoEvento(eventType);
        notif.setCanal(CanalTipo.EMAIL);
        notif.setDestinatario(email);
        notif.setAssunto(subject);
        notif.setCorpoResumo(truncate(body, 990));
        notif.setTentativas(1);
        try {
            emailSender.send(email, subject, body);
            notif.setStatus(StatusNotificacao.ENVIADA);
            notif.setEnviadoEm(Instant.now());
            recordMetric(CanalTipo.EMAIL, eventType, "success");
        } catch (Exception ex) {
            String err = sanitizeError(ex.getMessage(), null);
            notif.setStatus(StatusNotificacao.FALHA);
            notif.setUltimoErro(err);
            recordMetric(CanalTipo.EMAIL, eventType, "error");
            log.error("Falha ao enviar e-mail de notificação (evento={}, destino={}): {}", eventType, email, err);
        }
        notificacaoRepository.saveAndFlush(notif);
    }

    private void dispatchWebhook(
        UUID filialId,
        UUID eventId,
        String eventType,
        CanalNotificacao channel,
        String subject,
        String body,
        JsonNode payload
    ) {
        Notificacao notif = new Notificacao();
        notif.setFilialId(filialId);
        notif.setEventoOrigemId(eventId);
        notif.setTipoEvento(eventType);
        notif.setCanal(CanalTipo.WEBHOOK);
        notif.setCanalConfigId(channel.getId());
        notif.setDestinatario(CanalNotificacaoResponse.sanitizeDestination(channel.getDestino()));
        notif.setAssunto(subject);
        notif.setCorpoResumo(truncate(body, 990));
        notif.setTentativas(1);
        try {
            webhookSender.send(
                channel.getDestino(),
                channel.getSegredoHeader(),
                buildWebhookPayload(eventId, eventType, filialId, subject, body, payload)
            );
            notif.setStatus(StatusNotificacao.ENVIADA);
            notif.setEnviadoEm(Instant.now());
            recordMetric(CanalTipo.WEBHOOK, eventType, "success");
        } catch (Exception ex) {
            String err = sanitizeError(ex.getMessage(), channel.getSegredoHeader());
            notif.setStatus(StatusNotificacao.FALHA);
            notif.setUltimoErro(err);
            recordMetric(CanalTipo.WEBHOOK, eventType, "error");
            log.error("Falha ao enviar webhook de notificação (evento={}, canal={}): {}", eventType, channel.getNome(), err);
        }
        notificacaoRepository.saveAndFlush(notif);
    }

    private Map<String, Object> buildWebhookPayload(
        UUID eventId, String eventType, UUID filialId, String title, String message, JsonNode metadata
    ) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("eventId", eventId != null ? eventId.toString() : null);
        map.put("eventType", eventType);
        map.put("filialId", filialId.toString());
        map.put("title", title);
        map.put("message", message);
        map.put("occurredAt", Instant.now().toString());
        if (metadata != null) {
            map.put("metadata", metadata);
        }
        return map;
    }

    private String buildSubject(String eventType, JsonNode payload) {
        return switch (eventType) {
            case "CalibrationDueDetected" -> "[Calibração] Vencimento detectado — TAG " + textOrDefault(payload, "instrumentoTag", "N/A");
            case "BookingFailed" -> "[Alerta] Falha ao agendar calibração na terceirizada";
            case "BookingCancelled" -> "[Calibração] Agendamento externo cancelado";
            case "CertificateCollected" -> "[Calibração] Certificado " + textOrDefault(payload, "numeroCertificado", "") + " aguardando validação";
            case "CalibrationConcluded" -> "[Calibração] Certificado " + textOrDefault(payload, "numeroCertificado", "")
                + " — " + textOrDefault(payload, "statusValidacao", "CONCLUÍDO");
            default -> "[Calibração] Evento " + eventType;
        };
    }

    private String buildBody(String eventType, JsonNode payload) {
        return switch (eventType) {
            case "CalibrationDueDetected" -> "Instrumento " + textOrDefault(payload, "instrumentoTag", "N/A")
                + " (" + textOrDefault(payload, "instrumentoNome", "") + ") entrou na janela de calibração. Status: "
                + textOrDefault(payload, "status", "") + ". Data prevista: " + textOrDefault(payload, "dataPrevista", "") + ".";
            case "BookingFailed" -> "Falha ao registrar agendamento " + textOrDefault(payload, "agendamentoId", "")
                + " na terceirizada. Motivo: " + textOrDefault(payload, "motivoFalha", "Indisponibilidade externa") + ".";
            case "BookingCancelled" -> "Agendamento " + textOrDefault(payload, "agendamentoId", "")
                + " cancelado na terceirizada. Motivo: " + textOrDefault(payload, "motivo", "") + ".";
            case "CertificateCollected" -> "Certificado nº " + textOrDefault(payload, "numeroCertificado", "")
                + " coletado da terceirizada (data calibração: " + textOrDefault(payload, "dataCalibracao", "")
                + "). Aguardando validação técnica no sistema.";
            case "CalibrationConcluded" -> "Certificado nº " + textOrDefault(payload, "numeroCertificado", "")
                + " do instrumento " + textOrDefault(payload, "instrumentoTag", "")
                + " validado como " + textOrDefault(payload, "statusValidacao", "")
                + " por " + textOrDefault(payload, "validadoPorNome", "") + ".";
            default -> "Notificação de evento operacional: " + eventType;
        };
    }

    private void recordMetric(CanalTipo canal, String eventType, String outcome) {
        meterRegistry.counter(
            "fabrica.notifications.sent",
            "channel", canal.name().toLowerCase(),
            "eventType", eventType,
            "outcome", outcome
        ).increment();
    }

    private void markProcessed(UUID eventId, String eventType) {
        if (eventId != null && !eventoProcessadoRepository.existsById(eventId)) {
            eventoProcessadoRepository.saveAndFlush(new EventoProcessado(eventId, eventType, Instant.now()));
        }
    }

    private String sanitizeError(String msg, String secret) {
        String out = (msg == null || msg.isBlank()) ? "Falha no envio da notificação." : msg;
        if (secret != null && !secret.isBlank()) {
            out = out.replace(secret, "***");
        }
        out = out.replaceAll("(?i)(password|token|secret|authorization)=[^&\\s]+", "$1=***");
        return truncate(out, 480);
    }

    private String truncate(String s, int max) {
        return s.length() > max ? s.substring(0, max) : s;
    }

    private String textOrNull(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) return null;
        String t = node.get(field).asText();
        return t.isBlank() ? null : t;
    }

    private String textOrDefault(JsonNode node, String field, String fallback) {
        String v = textOrNull(node, field);
        return v != null ? v : fallback;
    }

    private UUID resolveFilialScope(UUID requestedFilial, AuthenticatedActor actor) {
        if (actor.isGlobalAdmin()) {
            return requestedFilial;
        }
        UUID actorFilial = UUID.fromString(actor.filialId());
        if (requestedFilial != null && !actorFilial.equals(requestedFilial)) {
            throw new AccessScopeDeniedException("Consulta de notificações fora da filial autorizada.");
        }
        return actorFilial;
    }
}
