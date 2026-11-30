package com.fabrica.equipment.controller;

import com.fabrica.equipment.dto.CreateTerceirizadaRequest;
import com.fabrica.equipment.dto.PageResponse;
import com.fabrica.equipment.dto.TerceirizadaResponse;
import com.fabrica.equipment.dto.UpdateTerceirizadaRequest;
import com.fabrica.equipment.security.AuthenticatedActor;
import com.fabrica.equipment.service.TerceirizadaService;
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
@RequestMapping("/api/v1/terceirizadas")
public class TerceirizadaController {

    private final TerceirizadaService service;

    public TerceirizadaController(TerceirizadaService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<PageResponse<TerceirizadaResponse>> list(
        @RequestParam(required = false) Boolean ativo,
        @RequestParam(required = false) String q,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(service.list(ativo, q, page, size));
    }

    @PostMapping
    public ResponseEntity<TerceirizadaResponse> create(
        @Valid @RequestBody CreateTerceirizadaRequest request,
        @AuthenticationPrincipal AuthenticatedActor actor
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(request, actor));
    }

    @GetMapping("/{id}")
    public ResponseEntity<TerceirizadaResponse> getById(@PathVariable UUID id) {
        return ResponseEntity.ok(service.getById(id));
    }

    @PatchMapping("/{id}")
    public ResponseEntity<TerceirizadaResponse> update(
        @PathVariable UUID id,
        @Valid @RequestBody UpdateTerceirizadaRequest request,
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
