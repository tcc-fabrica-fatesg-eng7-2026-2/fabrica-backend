package com.fabrica.integration.exception;

public class AccessScopeDeniedException extends RuntimeException {

    public AccessScopeDeniedException(String message) {
        super(message);
    }
}
