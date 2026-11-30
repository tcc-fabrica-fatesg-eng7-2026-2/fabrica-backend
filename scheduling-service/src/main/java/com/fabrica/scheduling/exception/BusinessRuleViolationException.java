package com.fabrica.scheduling.exception;

public class BusinessRuleViolationException extends RuntimeException {
    private final String field;

    public BusinessRuleViolationException(String message) {
        this(null, message);
    }

    public BusinessRuleViolationException(String field, String message) {
        super(message);
        this.field = field;
    }

    public String getField() {
        return field;
    }
}
