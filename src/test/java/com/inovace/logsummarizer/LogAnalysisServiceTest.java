package com.inovace.logsummarizer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.inovace.logsummarizer.exception.GeminiApiException;
import com.inovace.logsummarizer.model.LogEntry;
import com.inovace.logsummarizer.model.LogSummaryResponse;
import com.inovace.logsummarizer.service.GeminiClient;
import com.inovace.logsummarizer.service.LogAnalysisService;
import com.inovace.logsummarizer.service.PromptBuilder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LogAnalysisServiceTest {

    @Mock
    private GeminiClient geminiClient;

    @Mock
    private PromptBuilder promptBuilder;

    private LogAnalysisService logAnalysisService;

    private final List<LogEntry> sampleLogs = List.of(
            LogEntry.builder()
                    .timestamp("2025-10-15T10:00:05Z")
                    .level("ERROR")
                    .service("payment-service")
                    .message("Database connection timed out after 3001ms")
                    .build()
    );

    @BeforeEach
    void setUp() {
        logAnalysisService = new LogAnalysisService(geminiClient, promptBuilder, new ObjectMapper());
    }

    @Test
    void analyseLogs_parsesValidGeminiResponse() {
        String validJson = """
                {
                  "summary": "Database connectivity issues in payment-service.",
                  "key_error_signatures": ["Database connection timed out"],
                  "recommendation": "Check database load and network latency.",
                  "severity": "CRITICAL",
                  "affected_services": ["payment-service"]
                }
                """;

        when(promptBuilder.buildAnalysisPrompt(sampleLogs)).thenReturn("mock prompt");
        when(geminiClient.generateContent("mock prompt")).thenReturn(validJson);

        LogSummaryResponse response = logAnalysisService.analyseLogs(sampleLogs);

        assertThat(response.getSummary()).contains("Database connectivity");
        assertThat(response.getSeverity()).isEqualTo("CRITICAL");
        assertThat(response.getAffectedServices()).contains("payment-service");
        assertThat(response.getAnalysedLogCount()).isEqualTo(1);
    }

    @Test
    void analyseLogs_stripsMarkdownFences() {
        String withFences = """
                ```json
                {
                  "summary": "Test summary.",
                  "key_error_signatures": [],
                  "recommendation": "No action.",
                  "severity": "INFO",
                  "affected_services": []
                }
                ```
                """;

        when(promptBuilder.buildAnalysisPrompt(sampleLogs)).thenReturn("mock prompt");
        when(geminiClient.generateContent("mock prompt")).thenReturn(withFences);

        LogSummaryResponse response = logAnalysisService.analyseLogs(sampleLogs);

        assertThat(response.getSeverity()).isEqualTo("INFO");
    }

    @Test
    void analyseLogs_throwsGeminiApiExceptionOnInvalidJson() {
        when(promptBuilder.buildAnalysisPrompt(sampleLogs)).thenReturn("mock prompt");
        when(geminiClient.generateContent("mock prompt")).thenReturn("not valid json {{");

        assertThatThrownBy(() -> logAnalysisService.analyseLogs(sampleLogs))
                .isInstanceOf(GeminiApiException.class)
                .hasMessageContaining("could not be parsed as JSON");
    }

    @Test
    void analyseLogs_propagatesGeminiClientException() {
        when(promptBuilder.buildAnalysisPrompt(sampleLogs)).thenReturn("mock prompt");
        when(geminiClient.generateContent(anyString()))
                .thenThrow(new GeminiApiException("API timeout", 504));

        assertThatThrownBy(() -> logAnalysisService.analyseLogs(sampleLogs))
                .isInstanceOf(GeminiApiException.class)
                .hasMessageContaining("API timeout");
    }
}
