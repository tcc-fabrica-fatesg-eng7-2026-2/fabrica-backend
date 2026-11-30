package com.fabrica.equipment.exception;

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

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ProblemDetail> handleUnreadable(HttpMessageNotReadableException ex, HttpServletRequest request) {
        ProblemDetail problem = build(
            HttpStatus.BAD_REQUEST,
            "malformed-request",
            "Requisição malformada",
            "O corpo da requisição não pôde ser interpretado.",
            request.getRequestURI()
        );
        return respond(problem, HttpStatus.BAD_REQUEST);
    }

    @ExceptionHandler({AccessScopeDeniedException.class, AccessDeniedException.class})
    public ResponseEntity<ProblemDetail> handleForbidden(RuntimeException ex, HttpServletRequest request) {
        ProblemDetail problem = build(
            HttpStatus.FORBIDDEN,
            "access-denied",
            "Acesso negado",
            ex.getMessage() != null ? ex.getMessage() : "Você não tem permissão para executar esta operação.",
            request.getRequestURI()
        );
        return respond(problem, HttpStatus.FORBIDDEN);
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ProblemDetail> handleNotFound(ResourceNotFoundException ex, HttpServletRequest request) {
        ProblemDetail problem = build(
            HttpStatus.NOT_FOUND,
            "resource-not-found",
            "Recurso não encontrado",
            ex.getMessage(),
            request.getRequestURI()
        );
        return respond(problem, HttpStatus.NOT_FOUND);
    }

    @ExceptionHandler(DuplicateResourceException.class)
    public ResponseEntity<ProblemDetail> handleDuplicate(DuplicateResourceException ex, HttpServletRequest request) {
        ProblemDetail problem = build(
            HttpStatus.CONFLICT,
            "duplicate-resource",
            "Conflito de unicidade",
            ex.getMessage(),
            request.getRequestURI()
        );
        if (ex.getField() != null) {
            problem.setProperty("errors", List.of(Map.of(
                "field", ex.getField(),
                "code", "duplicate",
                "message", ex.getMessage()
            )));
        }
        return respond(problem, HttpStatus.CONFLICT);
    }

    @ExceptionHandler(BusinessRuleViolationException.class)
    public ResponseEntity<ProblemDetail> handleBusinessRule(BusinessRuleViolationException ex, HttpServletRequest request) {
        HttpStatus status = ex.getField() != null ? HttpStatus.UNPROCESSABLE_ENTITY : HttpStatus.CONFLICT;
        ProblemDetail problem = build(
            status,
            "business-rule-violation",
            "Violação de regra de negócio",
            ex.getMessage(),
            request.getRequestURI()
        );
        if (ex.getField() != null) {
            problem.setProperty("errors", List.of(Map.of(
                "field", ex.getField(),
                "code", "business_rule",
                "message", ex.getMessage()
            )));
        }
        return respond(problem, status);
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
