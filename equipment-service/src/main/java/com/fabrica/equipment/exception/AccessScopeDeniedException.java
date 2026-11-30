package com.fabrica.equipment.exception;

public class AccessScopeDeniedException extends RuntimeException {
    public AccessScopeDeniedException(String message) {
        super(message);
    }
}
