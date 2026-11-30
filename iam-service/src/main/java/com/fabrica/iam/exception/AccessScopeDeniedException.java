package com.fabrica.iam.exception;

public class AccessScopeDeniedException extends RuntimeException {
    public AccessScopeDeniedException(String message) {
        super(message);
    }
}
