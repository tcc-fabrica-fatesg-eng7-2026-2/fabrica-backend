package com.fabrica.scheduling.controller;

import com.fabrica.scheduling.domain.StatusAgendamento;
import com.fabrica.scheduling.dto.AgendamentoResponse;
import com.fabrica.scheduling.dto.AprovarAgendamentoRequest;
import com.fabrica.scheduling.dto.CancelarAgendamentoRequest;
import com.fabrica.scheduling.dto.CreateAgendamentoRequest;
import com.fabrica.scheduling.dto.PageResponse;
import com.fabrica.scheduling.security.AuthenticatedActor;
import com.fabrica.scheduling.service.AgendamentoService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/agendamentos")
public class AgendamentoController {

    private final AgendamentoService service;

    public AgendamentoController(AgendamentoService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<PageResponse<AgendamentoResponse>> list(
        @RequestParam(required = false) UUID filialId,
        @RequestParam(required = false) UUID instrumentoId,
        @RequestParam(required = false) StatusAgendamento status,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @AuthenticationPrincipal AuthenticatedActor actor
    ) {
        return ResponseEntity.ok(service.list(filialId, instrumentoId, status, page, size, actor));
    }

    @PostMapping
    public ResponseEntity<AgendamentoResponse> create(
        @Valid @RequestBody CreateAgendamentoRequest request,
        @AuthenticationPrincipal AuthenticatedActor actor
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(request, actor));
    }

    @GetMapping("/{id}")
    public ResponseEntity<AgendamentoResponse> getById(
        @PathVariable UUID id,
        @AuthenticationPrincipal AuthenticatedActor actor
    ) {
        return ResponseEntity.ok(service.getById(id, actor));
    }

    @PostMapping("/{id}/aprovar")
    public ResponseEntity<AgendamentoResponse> aprovar(
        @PathVariable UUID id,
        @Valid @RequestBody(required = false) AprovarAgendamentoRequest request,
        @AuthenticationPrincipal AuthenticatedActor actor
    ) {
        return ResponseEntity.ok(service.aprovar(id, request, actor));
    }

    @PostMapping("/{id}/cancelar")
    public ResponseEntity<AgendamentoResponse> cancelar(
        @PathVariable UUID id,
        @Valid @RequestBody CancelarAgendamentoRequest request,
        @AuthenticationPrincipal AuthenticatedActor actor
    ) {
        return ResponseEntity.ok(service.cancelar(id, request, actor));
    }

    @PostMapping("/{id}/reenviar")
    public ResponseEntity<AgendamentoResponse> reenviar(
        @PathVariable UUID id,
        @AuthenticationPrincipal AuthenticatedActor actor
    ) {
        return ResponseEntity.ok(service.reenviar(id, actor));
    }
}
