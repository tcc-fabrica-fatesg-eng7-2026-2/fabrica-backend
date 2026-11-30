package com.fabrica.scheduling.controller;

import com.fabrica.scheduling.dto.HealthResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

@RestController
@RequestMapping("/api/v1/health")
public class HealthController {

    private final String serviceName;

    public HealthController(@Value("${spring.application.name:scheduling-service}") String serviceName) {
        this.serviceName = serviceName;
    }

    @GetMapping
    public ResponseEntity<HealthResponse> health() {
        return ResponseEntity.ok(new HealthResponse("UP", serviceName, Instant.now()));
    }
}
