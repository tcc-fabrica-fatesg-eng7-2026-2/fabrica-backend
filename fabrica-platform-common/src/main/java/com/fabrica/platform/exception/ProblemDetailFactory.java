package com.fabrica.platform.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;

import java.net.URI;

public final class ProblemDetailFactory {

    public static final String PROBLEM_BASE = "https://fabrica.local/problems/";

    private ProblemDetailFactory() {
    }

    public static ProblemDetail build(HttpStatus status, String slug, String title, String detail, String instance) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(URI.create(PROBLEM_BASE + slug));
        problem.setTitle(title);
        if (instance != null && !instance.isBlank()) {
            problem.setInstance(URI.create(instance));
        }
        return problem;
    }

    public static ResponseEntity<ProblemDetail> respond(ProblemDetail problem, HttpStatus status) {
        return ResponseEntity.status(status)
            .contentType(MediaType.APPLICATION_PROBLEM_JSON)
            .body(problem);
    }

    public static ResponseEntity<ProblemDetail> internalServerError(String instance) {
        ProblemDetail problem = build(
            HttpStatus.INTERNAL_SERVER_ERROR,
            "internal-error",
            "Erro interno do servidor",
            "Ocorreu um erro interno inesperado ao processar a requisição.",
            instance
        );
        return respond(problem, HttpStatus.INTERNAL_SERVER_ERROR);
    }
}
