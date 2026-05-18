package com.inovace.logsummarizer.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.inovace.logsummarizer.exception.GeminiApiException;
import com.inovace.logsummarizer.model.LogEntry;
import com.inovace.logsummarizer.model.LogSummaryResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Core application service that orchestrates log analysis.
 *
 * <p>This service sits between the controller and the infrastructure
 * layer ({@link GeminiClient}, {@link PromptBuilder}), keeping each
 * component focused on a single concern:
 * <ul>
 *   <li>{@link PromptBuilder} — constructs the prompt</li>
 *   <li>{@link GeminiClient} — communicates with the API</li>
 *   <li>This class — parses the response and enriches it with metadata</li>
 * </ul>
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class LogAnalysisService {

    private final GeminiClient geminiClient;
    private final PromptBuilder promptBuilder;
    private final ObjectMapper objectMapper;

    /**
     * Analyses a batch of log entries using the Gemini LLM and returns
     * a structured {@link LogSummaryResponse}.
     *
     * @param logs the list of log entries to analyse
     * @return structured summary with anomaly details and recommendations
     * @throws GeminiApiException if the LLM call fails or the response cannot be parsed
     */
    public LogSummaryResponse analyseLogs(List<LogEntry> logs) {
        log.info("Starting log analysis for {} entries", logs.size());

        String prompt = promptBuilder.buildAnalysisPrompt(logs);
        String rawResponse = geminiClient.generateContent(prompt);
        LogSummaryResponse summary = parseGeminiResponse(rawResponse);

        // Enrich with server-side metadata not sourced from the LLM
        summary.setAnalysedLogCount(logs.size());

        log.info("Log analysis complete. Severity={}, AffectedServices={}",
                summary.getSeverity(), summary.getAffectedServices());

        return summary;
    }

    /**
     * Parses the raw JSON string from Gemini into a {@link LogSummaryResponse}.
     *
     * <p>Gemini is instructed to return JSON via {@code responseMimeType: "application/json"},
     * but we add defensive stripping of markdown fences as a fallback — older model versions
     * or certain edge cases can still include them despite the MIME type instruction.
     *
     * @param rawResponse raw text from Gemini
     * @return parsed response object
     * @throws GeminiApiException if the JSON cannot be parsed
     */
    private LogSummaryResponse parseGeminiResponse(String rawResponse) {
        String cleaned = stripMarkdownFences(rawResponse);

        try {
            return objectMapper.readValue(cleaned, LogSummaryResponse.class);
        } catch (JsonProcessingException e) {
            log.error("Failed to parse Gemini JSON response. Raw response: {}", rawResponse);
            throw new GeminiApiException(
                    "AI service returned a response that could not be parsed as JSON: " + e.getMessage(), e);
        }
    }

    /**
     * Strips markdown code fences (```json ... ```) that some LLM outputs include
     * despite explicit JSON MIME type instructions.
     */
    private String stripMarkdownFences(String text) {
        if (text == null) return "";
        String stripped = text.trim();
        if (stripped.startsWith("```")) {
            // Remove opening fence (```json or just ```)
            stripped = stripped.replaceFirst("^```[a-zA-Z]*\\n?", "");
            // Remove closing fence
            if (stripped.endsWith("```")) {
                stripped = stripped.substring(0, stripped.lastIndexOf("```"));
            }
        }
        return stripped.trim();
    }
}
