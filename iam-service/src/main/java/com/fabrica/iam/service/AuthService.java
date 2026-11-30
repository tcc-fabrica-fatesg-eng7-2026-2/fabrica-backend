package com.fabrica.iam.service;

import com.fabrica.iam.domain.Instrumentador;
import com.fabrica.iam.dto.AuthResponse;
import com.fabrica.iam.dto.InstrumentadorResponse;
import com.fabrica.iam.dto.LoginRequest;
import com.fabrica.iam.dto.RefreshTokenRequest;
import com.fabrica.iam.exception.InvalidCredentialsException;
import com.fabrica.iam.exception.ResourceNotFoundException;
import com.fabrica.iam.repository.InstrumentadorRepository;
import com.fabrica.iam.security.AuthenticatedActor;
import com.fabrica.iam.security.JwtService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private final InstrumentadorRepository repository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(
        InstrumentadorRepository repository,
        PasswordEncoder passwordEncoder,
        JwtService jwtService
    ) {
        this.repository = repository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        Instrumentador user = repository.findByLoginIgnoreCase(request.login().trim())
            .orElseThrow(() -> new InvalidCredentialsException("Credenciais inválidas."));

        if (!user.isAtivo() || !passwordEncoder.matches(request.senha(), user.getSenhaHash())) {
            throw new InvalidCredentialsException("Credenciais inválidas ou usuário inativo.");
        }

        return issueTokens(user);
    }

    @Transactional(readOnly = true)
    public AuthResponse refresh(RefreshTokenRequest request) {
        String token = request.refreshToken().trim();
        String login;
        try {
            login = jwtService.extractLogin(token);
        } catch (Exception ex) {
            throw new InvalidCredentialsException("Refresh token inválido ou expirado.");
        }

        if (login == null || !jwtService.isRefreshTokenValid(token, login)) {
            throw new InvalidCredentialsException("Refresh token inválido, expirado ou de tipo incorreto.");
        }

        Instrumentador user = repository.findByLoginIgnoreCase(login)
            .orElseThrow(() -> new InvalidCredentialsException("Usuário não encontrado ou inativo."));

        if (!user.isAtivo()) {
            throw new InvalidCredentialsException("Usuário inativo não pode renovar sessão.");
        }

        return issueTokens(user);
    }

    @Transactional(readOnly = true)
    public InstrumentadorResponse getCurrentUser(AuthenticatedActor actor) {
        Instrumentador user = repository.findById(actor.id())
            .orElseThrow(() -> new ResourceNotFoundException("Usuário autenticado não encontrado."));
        return InstrumentadorResponse.from(user);
    }

    private AuthResponse issueTokens(Instrumentador user) {
        String accessToken = jwtService.generateAccessToken(user);
        String refreshToken = jwtService.generateRefreshToken(user);
        return new AuthResponse(accessToken, refreshToken, "Bearer", jwtService.getExpirationSeconds());
    }
}
