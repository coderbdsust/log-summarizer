package com.inovace.logsummarizer.exception;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.net.URI;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Centralised error handling — converts exceptions to RFC 7807 Problem Details.
 *
 * <p>Spring Boot 3.x has native ProblemDetail support, so we leverage that
 * instead of a custom error envelope, keeping the API surface standards-compliant.
 */
@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

    /**
     * Bean Validation failures (e.g., missing required fields in the request body).
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetail> handleValidation(MethodArgumentNotValidException ex) {
        Map<String, String> fieldErrors = ex.getBindingResult().getFieldErrors().stream()
                .collect(Collectors.toMap(
                        FieldError::getField,
                        fe -> fe.getDefaultMessage() != null ? fe.getDefaultMessage() : "invalid value",
                        (a, b) -> a  // keep first on duplicate field
                ));

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST,
                "Request validation failed. Check the 'errors' field for details."
        );
        problem.setType(URI.create("https://logsummarizer.inovace.com/errors/validation-error"));
        problem.setProperty("errors", fieldErrors);
        return ResponseEntity.badRequest().body(problem);
    }

    /**
     * Gemini API communication errors — upstream dependency failures.
     */
    @ExceptionHandler(GeminiApiException.class)
    public ResponseEntity<ProblemDetail> handleGeminiError(GeminiApiException ex) {
        log.error("Gemini API error [status={}]: {}", ex.getStatusCode(), ex.getMessage());

        HttpStatus status = ex.getStatusCode() == 429
                ? HttpStatus.TOO_MANY_REQUESTS
                : HttpStatus.BAD_GATEWAY;

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                status,
                "The AI analysis service is temporarily unavailable. Please retry shortly."
        );
        problem.setType(URI.create("https://logsummarizer.inovace.com/errors/ai-service-error"));
        return ResponseEntity.status(status).body(problem);
    }

    /**
     * Catch-all for unexpected runtime errors.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleGeneric(Exception ex) {
        log.error("Unhandled exception: {}", ex.getMessage(), ex);

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "An unexpected error occurred. Please contact support if the issue persists."
        );
        problem.setType(URI.create("https://logsummarizer.inovace.com/errors/internal-error"));
        return ResponseEntity.internalServerError().body(problem);
    }
}
