package com.inovace.logsummarizer.exception;

/**
 * Thrown when the Gemini API returns an unexpected status code
 * or a response that cannot be parsed into the expected JSON schema.
 */
public class GeminiApiException extends RuntimeException {

    private final int statusCode;

    public GeminiApiException(String message, int statusCode) {
        super(message);
        this.statusCode = statusCode;
    }

    public GeminiApiException(String message, Throwable cause) {
        super(message, cause);
        this.statusCode = 0;
    }

    public int getStatusCode() {
        return statusCode;
    }
}
