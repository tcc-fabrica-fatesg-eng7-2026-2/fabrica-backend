package com.fabrica.scheduling.controller;

import com.fabrica.scheduling.domain.SituacaoPrazo;
import com.fabrica.scheduling.dto.PageResponse;
import com.fabrica.scheduling.dto.PainelVencimentoItemResponse;
import com.fabrica.scheduling.dto.UpdateCronogramaRequest;
import com.fabrica.scheduling.security.AuthenticatedActor;
import com.fabrica.scheduling.service.PainelVencimentoService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class PainelVencimentoController {

    private final PainelVencimentoService service;

    public PainelVencimentoController(PainelVencimentoService service) {
        this.service = service;
    }

    @GetMapping("/painel/vencimentos")
    public ResponseEntity<PageResponse<PainelVencimentoItemResponse>> list(
        @RequestParam(required = false) UUID filialId,
        @RequestParam(required = false) UUID departamentoId,
        @RequestParam(required = false) SituacaoPrazo situacaoPrazo,
        @RequestParam(required = false) Boolean equipamentoCritico,
        @RequestParam(required = false) String q,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @AuthenticationPrincipal AuthenticatedActor actor
    ) {
        return ResponseEntity.ok(service.list(filialId, departamentoId, situacaoPrazo, equipamentoCritico, q, page, size, actor));
    }

    @PutMapping("/instrumentos/{instrumentoId}/cronograma")
    public ResponseEntity<PainelVencimentoItemResponse> updateCronograma(
        @PathVariable UUID instrumentoId,
        @Valid @RequestBody UpdateCronogramaRequest request,
        @AuthenticationPrincipal AuthenticatedActor actor
    ) {
        return ResponseEntity.ok(service.updateCronograma(instrumentoId, request, actor));
    }
}
