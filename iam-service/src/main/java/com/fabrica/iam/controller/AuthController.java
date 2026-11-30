package com.fabrica.iam.controller;

import com.fabrica.iam.dto.AuthResponse;
import com.fabrica.iam.dto.InstrumentadorResponse;
import com.fabrica.iam.dto.LoginRequest;
import com.fabrica.iam.dto.RefreshTokenRequest;
import com.fabrica.iam.security.AuthenticatedActor;
import com.fabrica.iam.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(authService.login(request));
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthResponse> refresh(@Valid @RequestBody RefreshTokenRequest request) {
        return ResponseEntity.ok(authService.refresh(request));
    }

    @GetMapping("/me")
    public ResponseEntity<InstrumentadorResponse> me(@AuthenticationPrincipal AuthenticatedActor actor) {
        return ResponseEntity.ok(authService.getCurrentUser(actor));
    }
}
