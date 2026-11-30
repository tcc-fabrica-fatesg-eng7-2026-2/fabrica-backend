package com.fabrica.notification.exception;

public class AccessScopeDeniedException extends RuntimeException {
    public AccessScopeDeniedException(String message) {
        super(message);
    }
}
