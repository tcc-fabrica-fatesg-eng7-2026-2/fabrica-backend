package com.fabrica.integration.exception;

import com.fabrica.integration.client.MetrikaClientException;
import com.fabrica.platform.exception.ProblemDetailFactory;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.net.URI;
import java.util.List;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private static final String PROBLEM_BASE = "https://fabrica.local/problems/";

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetail> handleValidation(MethodArgumentNotValidException ex, HttpServletRequest request) {
        ProblemDetail problem = build(
            HttpStatus.UNPROCESSABLE_ENTITY,
            "validation-error",
            "Erro de validação",
            "Um ou mais campos são inválidos.",
            request.getRequestURI()
        );
        List<Map<String, String>> errors = ex.getBindingResult().getFieldErrors().stream()
            .map(err -> Map.of(
                "field", err.getField(),
                "code", err.getCode() != null ? err.getCode() : "invalid",
                "message", err.getDefaultMessage() != null ? err.getDefaultMessage() : "Valor inválido."
            ))
            .toList();
        problem.setProperty("errors", errors);
        return respond(problem, HttpStatus.UNPROCESSABLE_ENTITY);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ProblemDetail> handleBadRequest(Exception ex, HttpServletRequest request) {
        return respond(build(
            HttpStatus.BAD_REQUEST,
            "malformed-request",
            "Requisição malformada",
            "Parâmetro ou corpo da requisição inválido.",
            request.getRequestURI()
        ), HttpStatus.BAD_REQUEST);
    }

    @ExceptionHandler({AccessScopeDeniedException.class, AccessDeniedException.class})
    public ResponseEntity<ProblemDetail> handleForbidden(RuntimeException ex, HttpServletRequest request) {
        return respond(build(
            HttpStatus.FORBIDDEN,
            "access-denied",
            "Acesso negado",
            ex.getMessage() != null ? ex.getMessage() : "Você não tem permissão para executar esta operação.",
            request.getRequestURI()
        ), HttpStatus.FORBIDDEN);
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ProblemDetail> handleNotFound(ResourceNotFoundException ex, HttpServletRequest request) {
        return respond(build(
            HttpStatus.NOT_FOUND,
            "resource-not-found",
            "Recurso não encontrado",
            ex.getMessage() != null ? ex.getMessage() : "Recurso não encontrado.",
            request.getRequestURI()
        ), HttpStatus.NOT_FOUND);
    }

    @ExceptionHandler(CertificateNotAvailableException.class)
    public ResponseEntity<ProblemDetail> handleCertificateNotAvailable(CertificateNotAvailableException ex, HttpServletRequest request) {
        return respond(build(
            HttpStatus.CONFLICT,
            "certificate-not-available",
            "Certificado indisponível",
            ex.getMessage() != null ? ex.getMessage() : "O certificado ainda não está disponível para download.",
            request.getRequestURI()
        ), HttpStatus.CONFLICT);
    }

    @ExceptionHandler(MetrikaClientException.class)
    public ResponseEntity<ProblemDetail> handleMetrikaError(MetrikaClientException ex, HttpServletRequest request) {
        return respond(build(
            HttpStatus.BAD_GATEWAY,
            "external-integration-error",
            "Erro de integração externa",
            "Falha ao comunicar com o sistema da empresa terceirizada.",
            request.getRequestURI()
        ), HttpStatus.BAD_GATEWAY);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Erro interno inesperado em {} {}: {}", request.getMethod(), request.getRequestURI(), ex.getMessage(), ex);
        return ProblemDetailFactory.internalServerError(request.getRequestURI());
    }

    private ProblemDetail build(HttpStatus status, String slug, String title, String detail, String instance) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(URI.create(PROBLEM_BASE + slug));
        problem.setTitle(title);
        problem.setInstance(URI.create(instance));
        return problem;
    }

    private ResponseEntity<ProblemDetail> respond(ProblemDetail problem, HttpStatus status) {
        return ResponseEntity.status(status)
            .contentType(MediaType.APPLICATION_PROBLEM_JSON)
            .body(problem);
    }
}
