package com.fabrica.integration.controller;

import com.fabrica.integration.domain.StatusIntegracao;
import com.fabrica.integration.domain.TipoOperacaoIntegracao;
import com.fabrica.integration.dto.IntegracaoCalibracaoResponse;
import com.fabrica.integration.dto.LogIntegracaoResponse;
import com.fabrica.integration.dto.PageResponse;
import com.fabrica.integration.dto.SincronizacaoResumoResponse;
import com.fabrica.integration.security.AuthenticatedActor;
import com.fabrica.integration.service.CalibrationBookingService;
import com.fabrica.integration.service.CertificatePollingService;
import com.fabrica.integration.service.IntegracaoQueryService;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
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
@RequestMapping("/api/v1/integracoes")
public class IntegracaoController {

    private final IntegracaoQueryService queryService;
    private final CertificatePollingService pollingService;
    private final CalibrationBookingService bookingService;

    public IntegracaoController(
        IntegracaoQueryService queryService,
        CertificatePollingService pollingService,
        CalibrationBookingService bookingService
    ) {
        this.queryService = queryService;
        this.pollingService = pollingService;
        this.bookingService = bookingService;
    }

    @GetMapping("/status")
    public ResponseEntity<PageResponse<IntegracaoCalibracaoResponse>> listarStatus(
        @RequestParam(required = false) UUID filialId,
        @RequestParam(required = false) UUID agendamentoId,
        @RequestParam(required = false) StatusIntegracao status,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @AuthenticationPrincipal AuthenticatedActor actor
    ) {
        return ResponseEntity.ok(queryService.listarStatus(filialId, agendamentoId, status, page, size, actor));
    }

    @GetMapping("/logs")
    public ResponseEntity<PageResponse<LogIntegracaoResponse>> listarLogs(
        @RequestParam(required = false) UUID filialId,
        @RequestParam(required = false) UUID agendamentoId,
        @RequestParam(required = false) TipoOperacaoIntegracao tipoOperacao,
        @RequestParam(required = false) Boolean sucesso,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @AuthenticationPrincipal AuthenticatedActor actor
    ) {
        return ResponseEntity.ok(queryService.listarLogs(filialId, agendamentoId, tipoOperacao, sucesso, page, size, actor));
    }

    @PostMapping("/sincronizar")
    public ResponseEntity<SincronizacaoResumoResponse> sincronizar() {
        return ResponseEntity.ok(pollingService.sincronizarCertificados());
    }

    @GetMapping("/{agendamentoId}/certificado/pdf")
    public ResponseEntity<byte[]> downloadCertificadoPdf(
        @PathVariable UUID agendamentoId,
        @AuthenticationPrincipal AuthenticatedActor actor
    ) {
        CalibrationBookingService.CertificatePdfDownload pdf = bookingService.downloadCertificatePdf(agendamentoId, actor);
        return ResponseEntity.ok()
            .contentType(MediaType.APPLICATION_PDF)
            .header(
                HttpHeaders.CONTENT_DISPOSITION,
                ContentDisposition.attachment().filename(pdf.filename()).build().toString()
            )
            .body(pdf.content());
    }
}
