package com.fabrica.equipment.controller;

import com.fabrica.equipment.domain.ClassificacaoInstrumento;
import com.fabrica.equipment.domain.FrequenciaCalibracao;
import com.fabrica.equipment.dto.CreateInstrumentoRequest;
import com.fabrica.equipment.dto.InstrumentoImportResponse;
import com.fabrica.equipment.dto.InstrumentoResponse;
import com.fabrica.equipment.dto.PageResponse;
import com.fabrica.equipment.dto.UpdateInstrumentoRequest;
import com.fabrica.equipment.security.AuthenticatedActor;
import com.fabrica.equipment.service.InstrumentoImportService;
import com.fabrica.equipment.service.InstrumentoService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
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
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/instrumentos")
public class InstrumentoController {

    private final InstrumentoService service;
    private final InstrumentoImportService importService;

    public InstrumentoController(InstrumentoService service, InstrumentoImportService importService) {
        this.service = service;
        this.importService = importService;
    }

    @GetMapping
    public ResponseEntity<PageResponse<InstrumentoResponse>> list(
        @RequestParam(required = false) UUID filialId,
        @RequestParam(required = false) UUID departamentoId,
        @RequestParam(required = false) UUID terceirizadaPadraoId,
        @RequestParam(required = false) ClassificacaoInstrumento classificacao,
        @RequestParam(required = false) Boolean equipamentoCritico,
        @RequestParam(required = false) FrequenciaCalibracao frequencia,
        @RequestParam(required = false) Boolean agendamentoAutomatico,
        @RequestParam(required = false) Boolean ativo,
        @RequestParam(required = false) String q,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @AuthenticationPrincipal AuthenticatedActor actor
    ) {
        return ResponseEntity.ok(service.list(
            filialId, departamentoId, terceirizadaPadraoId, classificacao,
            equipamentoCritico, frequencia, agendamentoAutomatico, ativo, q, page, size, actor
        ));
    }

    @PostMapping
    public ResponseEntity<InstrumentoResponse> create(
        @Valid @RequestBody CreateInstrumentoRequest request,
        @AuthenticationPrincipal AuthenticatedActor actor
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(request, actor));
    }

    @PostMapping(value = "/importacao", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<InstrumentoImportResponse> importPlanilha(
        @RequestParam("file") MultipartFile file,
        @RequestParam(required = false) UUID filialId,
        @AuthenticationPrincipal AuthenticatedActor actor
    ) {
        return ResponseEntity.ok(importService.importFile(file, filialId, actor));
    }

    @GetMapping("/{id}")
    public ResponseEntity<InstrumentoResponse> getById(
        @PathVariable UUID id,
        @AuthenticationPrincipal AuthenticatedActor actor
    ) {
        return ResponseEntity.ok(service.getById(id, actor));
    }

    @PatchMapping("/{id}")
    public ResponseEntity<InstrumentoResponse> update(
        @PathVariable UUID id,
        @Valid @RequestBody UpdateInstrumentoRequest request,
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
