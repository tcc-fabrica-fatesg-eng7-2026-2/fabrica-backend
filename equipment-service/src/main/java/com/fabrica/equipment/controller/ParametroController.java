package com.fabrica.equipment.controller;

import com.fabrica.equipment.dto.ParametroResolvedResponse;
import com.fabrica.equipment.dto.UpsertParametroValorRequest;
import com.fabrica.equipment.security.AuthenticatedActor;
import com.fabrica.equipment.service.ParametroService;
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

import java.util.List;

@RestController
@RequestMapping("/api/v1/parametros")
public class ParametroController {

    private final ParametroService service;

    public ParametroController(ParametroService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<List<ParametroResolvedResponse>> list(
        @RequestParam(required = false) String filialId,
        @AuthenticationPrincipal AuthenticatedActor actor
    ) {
        return ResponseEntity.ok(service.listResolved(filialId, actor));
    }

    @PutMapping("/{chave}")
    public ResponseEntity<ParametroResolvedResponse> upsert(
        @PathVariable String chave,
        @Valid @RequestBody UpsertParametroValorRequest request,
        @AuthenticationPrincipal AuthenticatedActor actor
    ) {
        return ResponseEntity.ok(service.upsert(chave, request, actor));
    }
}
