package com.fabrica.scheduling.controller;

import com.fabrica.scheduling.domain.StatusValidacaoCertificado;
import com.fabrica.scheduling.dto.CertificadoResponse;
import com.fabrica.scheduling.dto.PageResponse;
import com.fabrica.scheduling.dto.ValidarCertificadoRequest;
import com.fabrica.scheduling.security.AuthenticatedActor;
import com.fabrica.scheduling.service.CertificadoService;
import jakarta.validation.Valid;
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
@RequestMapping("/api/v1/certificados")
public class CertificadoController {

    private final CertificadoService service;

    public CertificadoController(CertificadoService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<PageResponse<CertificadoResponse>> list(
        @RequestParam(required = false) UUID filialId,
        @RequestParam(required = false) UUID instrumentoId,
        @RequestParam(required = false) StatusValidacaoCertificado statusValidacao,
        @RequestParam(required = false) String q,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @AuthenticationPrincipal AuthenticatedActor actor
    ) {
        return ResponseEntity.ok(service.list(filialId, instrumentoId, statusValidacao, q, page, size, actor));
    }

    @GetMapping("/{id}")
    public ResponseEntity<CertificadoResponse> getById(
        @PathVariable UUID id,
        @AuthenticationPrincipal AuthenticatedActor actor
    ) {
        return ResponseEntity.ok(service.getById(id, actor));
    }

    @PostMapping("/{id}/validar")
    public ResponseEntity<CertificadoResponse> validar(
        @PathVariable UUID id,
        @Valid @RequestBody ValidarCertificadoRequest request,
        @AuthenticationPrincipal AuthenticatedActor actor
    ) {
        return ResponseEntity.ok(service.validar(id, request, actor));
    }
}
