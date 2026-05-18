package com.inovace.logsummarizer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.inovace.logsummarizer.model.LogEntry;
import com.inovace.logsummarizer.service.PromptBuilder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PromptBuilderTest {

    private PromptBuilder promptBuilder;

    @BeforeEach
    void setUp() {
        promptBuilder = new PromptBuilder(new ObjectMapper());
    }

    @Test
    void buildAnalysisPrompt_includesLogCount() {
        List<LogEntry> logs = List.of(
                LogEntry.builder()
                        .timestamp("2025-10-15T10:00:00Z")
                        .level("ERROR")
                        .service("payment-service")
                        .message("Database connection timed out")
                        .build(),
                LogEntry.builder()
                        .timestamp("2025-10-15T10:00:01Z")
                        .level("WARN")
                        .service("auth-service")
                        .message("Login attempt failed")
                        .build()
        );

        String prompt = promptBuilder.buildAnalysisPrompt(logs);

        assertThat(prompt).contains("Total log entries: 2");
        assertThat(prompt).contains("ERROR=1");
        assertThat(prompt).contains("WARN=1");
    }

    @Test
    void buildAnalysisPrompt_containsRequiredInstructions() {
        List<LogEntry> logs = List.of(
                LogEntry.builder()
                        .timestamp("2025-10-15T10:00:00Z")
                        .level("ERROR")
                        .service("test-service")
                        .message("Test error")
                        .build()
        );

        String prompt = promptBuilder.buildAnalysisPrompt(logs);

        // Verify key prompt engineering elements are present
        assertThat(prompt).contains("CAUSAL RELATIONSHIPS");
        assertThat(prompt).contains("severity");
        assertThat(prompt).contains("CRITICAL");
        assertThat(prompt).contains("affected_services");
        assertThat(prompt).contains("key_error_signatures");
        assertThat(prompt).contains("recommendation");
    }

    @Test
    void buildAnalysisPrompt_serialisesLogFieldsCorrectly() {
        List<LogEntry> logs = List.of(
                LogEntry.builder()
                        .timestamp("2025-10-15T10:00:05Z")
                        .level("ERROR")
                        .service("payment-service")
                        .message("Database connection timed out after 3001ms")
                        .build()
        );

        String prompt = promptBuilder.buildAnalysisPrompt(logs);

        assertThat(prompt).contains("payment-service");
        assertThat(prompt).contains("Database connection timed out after 3001ms");
    }
}
