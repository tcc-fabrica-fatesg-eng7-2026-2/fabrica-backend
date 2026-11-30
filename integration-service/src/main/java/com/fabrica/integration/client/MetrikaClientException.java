package com.fabrica.integration.client;

public class MetrikaClientException extends RuntimeException {

    private final Integer externalStatusCode;
    private final boolean retryable;

    public MetrikaClientException(String message, Integer externalStatusCode, boolean retryable) {
        super(message);
        this.externalStatusCode = externalStatusCode;
        this.retryable = retryable;
    }

    public MetrikaClientException(String message, Integer externalStatusCode, boolean retryable, Throwable cause) {
        super(message, cause);
        this.externalStatusCode = externalStatusCode;
        this.retryable = retryable;
    }

    public Integer getExternalStatusCode() {
        return externalStatusCode;
    }

    public boolean isRetryable() {
        return retryable;
    }
}
