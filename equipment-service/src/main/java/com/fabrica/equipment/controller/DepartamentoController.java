package com.fabrica.equipment.controller;

import com.fabrica.equipment.dto.CreateDepartamentoRequest;
import com.fabrica.equipment.dto.DepartamentoResponse;
import com.fabrica.equipment.dto.PageResponse;
import com.fabrica.equipment.dto.UpdateDepartamentoRequest;
import com.fabrica.equipment.security.AuthenticatedActor;
import com.fabrica.equipment.service.DepartamentoService;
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
@RequestMapping("/api/v1/departamentos")
public class DepartamentoController {

    private final DepartamentoService service;

    public DepartamentoController(DepartamentoService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<PageResponse<DepartamentoResponse>> list(
        @RequestParam(required = false) UUID filialId,
        @RequestParam(required = false) Boolean ativo,
        @RequestParam(required = false) String q,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @AuthenticationPrincipal AuthenticatedActor actor
    ) {
        return ResponseEntity.ok(service.list(filialId, ativo, q, page, size, actor));
    }

    @PostMapping
    public ResponseEntity<DepartamentoResponse> create(
        @Valid @RequestBody CreateDepartamentoRequest request,
        @AuthenticationPrincipal AuthenticatedActor actor
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(request, actor));
    }

    @GetMapping("/{id}")
    public ResponseEntity<DepartamentoResponse> getById(
        @PathVariable UUID id,
        @AuthenticationPrincipal AuthenticatedActor actor
    ) {
        return ResponseEntity.ok(service.getById(id, actor));
    }

    @PatchMapping("/{id}")
    public ResponseEntity<DepartamentoResponse> update(
        @PathVariable UUID id,
        @Valid @RequestBody UpdateDepartamentoRequest request,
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
