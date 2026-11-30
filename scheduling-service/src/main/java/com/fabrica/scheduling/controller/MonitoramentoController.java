package com.fabrica.scheduling.controller;

import com.fabrica.scheduling.dto.MonitoramentoExecucaoResponse;
import com.fabrica.scheduling.service.VencimentoMonitorService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/monitoramento")
public class MonitoramentoController {

    private final VencimentoMonitorService monitorService;

    public MonitoramentoController(VencimentoMonitorService monitorService) {
        this.monitorService = monitorService;
    }

    @PostMapping("/executar")
    public ResponseEntity<MonitoramentoExecucaoResponse> executar() {
        return ResponseEntity.ok(monitorService.executarMonitoramento());
    }
}
