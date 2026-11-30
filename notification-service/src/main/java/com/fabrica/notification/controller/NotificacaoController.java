package com.fabrica.notification.controller;

import com.fabrica.notification.domain.CanalTipo;
import com.fabrica.notification.domain.StatusNotificacao;
import com.fabrica.notification.dto.NotificacaoResponse;
import com.fabrica.notification.service.NotificationDispatchService;
import com.fabrica.platform.dto.PageResponse;
import com.fabrica.platform.security.AuthenticatedActor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/notificacoes")
public class NotificacaoController {

    private final NotificationDispatchService dispatchService;

    public NotificacaoController(NotificationDispatchService dispatchService) {
        this.dispatchService = dispatchService;
    }

    @GetMapping
    public ResponseEntity<PageResponse<NotificacaoResponse>> list(
        @RequestParam(required = false) UUID filialId,
        @RequestParam(required = false) CanalTipo canal,
        @RequestParam(required = false) StatusNotificacao status,
        @RequestParam(required = false) String tipoEvento,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @AuthenticationPrincipal AuthenticatedActor actor
    ) {
        return ResponseEntity.ok(dispatchService.list(filialId, canal, status, tipoEvento, page, size, actor));
    }

    @PostMapping("/{id}/reenviar")
    public ResponseEntity<NotificacaoResponse> resend(
        @PathVariable UUID id,
        @AuthenticationPrincipal AuthenticatedActor actor
    ) {
        return ResponseEntity.ok(dispatchService.resend(id, actor));
    }
}
