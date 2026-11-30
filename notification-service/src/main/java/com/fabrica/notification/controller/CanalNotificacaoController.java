package com.fabrica.notification.controller;

import com.fabrica.notification.dto.CanalNotificacaoRequest;
import com.fabrica.notification.dto.CanalNotificacaoResponse;
import com.fabrica.notification.service.CanalNotificacaoService;
import com.fabrica.platform.dto.PageResponse;
import com.fabrica.platform.security.AuthenticatedActor;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/canais-notificacao")
public class CanalNotificacaoController {

    private final CanalNotificacaoService service;

    public CanalNotificacaoController(CanalNotificacaoService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<PageResponse<CanalNotificacaoResponse>> list(
        @RequestParam(required = false) UUID filialId,
        @RequestParam(required = false) Boolean ativo,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @AuthenticationPrincipal AuthenticatedActor actor
    ) {
        return ResponseEntity.ok(service.list(filialId, ativo, page, size, actor));
    }

    @PostMapping
    public ResponseEntity<CanalNotificacaoResponse> create(
        @Valid @RequestBody CanalNotificacaoRequest request,
        @AuthenticationPrincipal AuthenticatedActor actor
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(request, actor));
    }

    @PatchMapping("/{id}")
    public ResponseEntity<CanalNotificacaoResponse> update(
        @PathVariable UUID id,
        @Valid @RequestBody CanalNotificacaoRequest request,
        @AuthenticationPrincipal AuthenticatedActor actor
    ) {
        return ResponseEntity.ok(service.update(id, request, actor));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deactivate(
        @PathVariable UUID id,
        @AuthenticationPrincipal AuthenticatedActor actor
    ) {
        service.deactivate(id, actor);
        return ResponseEntity.noContent().build();
    }
}
