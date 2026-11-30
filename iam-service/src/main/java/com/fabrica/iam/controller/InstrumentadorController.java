package com.fabrica.iam.controller;

import com.fabrica.iam.domain.Role;
import com.fabrica.iam.dto.CreateInstrumentadorRequest;
import com.fabrica.iam.dto.InstrumentadorPageResponse;
import com.fabrica.iam.dto.InstrumentadorResponse;
import com.fabrica.iam.dto.UpdateInstrumentadorRequest;
import com.fabrica.iam.security.AuthenticatedActor;
import com.fabrica.iam.service.InstrumentadorService;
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
@RequestMapping("/api/v1/instrumentadores")
public class InstrumentadorController {

    private final InstrumentadorService service;

    public InstrumentadorController(InstrumentadorService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<InstrumentadorPageResponse> list(
        @RequestParam(required = false) String filialId,
        @RequestParam(required = false) Boolean ativo,
        @RequestParam(required = false) Role role,
        @RequestParam(required = false) String q,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @AuthenticationPrincipal AuthenticatedActor actor
    ) {
        return ResponseEntity.ok(service.list(filialId, ativo, role, q, page, size, actor));
    }

    @PostMapping
    public ResponseEntity<InstrumentadorResponse> create(
        @Valid @RequestBody CreateInstrumentadorRequest request,
        @AuthenticationPrincipal AuthenticatedActor actor
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(request, actor));
    }

    @GetMapping("/{id}")
    public ResponseEntity<InstrumentadorResponse> getById(
        @PathVariable UUID id,
        @AuthenticationPrincipal AuthenticatedActor actor
    ) {
        return ResponseEntity.ok(service.getById(id, actor));
    }

    @PatchMapping("/{id}")
    public ResponseEntity<InstrumentadorResponse> update(
        @PathVariable UUID id,
        @Valid @RequestBody UpdateInstrumentadorRequest request,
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
