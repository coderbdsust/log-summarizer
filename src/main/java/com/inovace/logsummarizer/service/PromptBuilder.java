package com.inovace.logsummarizer.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.inovace.logsummarizer.model.LogEntry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Responsible for constructing the prompt sent to the Gemini LLM.
 *
 * <p><strong>Prompt Engineering Rationale:</strong>
 * <ol>
 *   <li><b>Role framing</b> — assigning the model the persona of a "Senior Site
 *       Reliability Engineer" grounds its reasoning in operational expertise and
 *       reduces generic/surface-level answers.</li>
 *   <li><b>Explicit JSON schema</b> — providing the exact output structure as part
 *       of the instruction (rather than just saying "return JSON") dramatically
 *       reduces hallucinated field names and missing keys.</li>
 *   <li><b>Negative constraints</b> — "Do NOT include log lines verbatim" prevents
 *       the model from padding the response with raw data, which wastes tokens and
 *       obscures the actual analysis.</li>
 *   <li><b>Causal chain instruction</b> — explicitly asking the model to look for
 *       causal relationships (e.g., DB timeouts → login failures) is the key
 *       differentiator from a simple log grep tool.</li>
 *   <li><b>Severity calibration</b> — defining what each severity level means in
 *       operational terms (INFO/WARNING/CRITICAL) ensures the field is actionable
 *       downstream (e.g., PagerDuty routing).</li>
 *   <li><b>Low temperature (0.2)</b> — configured at the API level; deterministic
 *       output is preferred for diagnostic tools. We document it here as a reminder.</li>
 * </ol>
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class PromptBuilder {

    private final ObjectMapper objectMapper;

    /**
     * Builds the full prompt string from a list of log entries.
     *
     * <p>The logs are serialised to a compact JSON array so the model receives
     * structured, machine-readable data rather than freeform text — this
     * reduces ambiguity in timestamp and field parsing.
     *
     * @param logs the batch of log entries to analyse
     * @return the complete prompt string ready for submission to Gemini
     */
    public String buildAnalysisPrompt(List<LogEntry> logs) {
        String logsJson = serialiseLogs(logs);
        Map<String, String> levelCounts = computeLevelCounts(logs);

        return """
                You are a Senior Site Reliability Engineer (SRE) with deep expertise in \
                distributed systems, log analysis, and incident investigation. \
                You are precise, concise, and your analysis is always actionable.
                
                ## TASK
                Analyse the batch of application logs provided below. Your goal is to:
                1. Identify recurring errors, anomalies, and unusual patterns across services.
                2. Detect potential CAUSAL RELATIONSHIPS between events \
                   (e.g., a database connection timeout in service A causing authentication \
                   failures in service B 2 seconds later).
                3. Assess the overall operational severity of the issues found.
                4. Provide a concise, actionable recommendation for the on-call engineer.
                
                ## LOG BATCH STATISTICS
                - Total log entries: %d
                - Level distribution: %s
                
                ## LOG DATA (JSON array)
                %s
                
                ## OUTPUT REQUIREMENTS
                You MUST respond with ONLY a valid JSON object. Do NOT include markdown fences, \
                preamble, or any text outside the JSON object.
                
                The JSON object MUST conform to this exact schema:
                {
                  "summary": "<string: 2-4 sentence high-level summary of the dominant issue(s). \
                Focus on root cause hypothesis, not a list of errors.>",
                
                  "key_error_signatures": [
                    "<string: exact recurring error message pattern or signature 1>",
                    "<string: exact recurring error message pattern or signature 2>"
                  ],
                
                  "recommendation": "<string: 1-3 concrete, actionable steps for the on-call \
                engineer. Be specific — name the service, metric, or component to investigate.>",
                
                  "severity": "<string: exactly one of: INFO | WARNING | CRITICAL. \
                Use CRITICAL if data loss, payment failures, or complete service outage is indicated. \
                Use WARNING if degraded performance or partial failures are indicated. \
                Use INFO if the logs contain only non-urgent anomalies or isolated errors.>",
                
                  "affected_services": [
                    "<string: service name 1>",
                    "<string: service name 2>"
                  ]
                }
                
                ## CONSTRAINTS
                - Do NOT reproduce raw log lines verbatim in your response.
                - Do NOT speculate beyond what the log data supports.
                - If the logs contain no anomalies or are all INFO-level noise, \
                  set severity to "INFO" and state that clearly in the summary.
                - The "affected_services" array must only contain service names \
                  that appear in the log data.
                """.formatted(logs.size(), formatLevelCounts(levelCounts), logsJson);
    }

    private String serialiseLogs(List<LogEntry> logs) {
        try {
            return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(logs);
        } catch (JsonProcessingException e) {
            log.warn("Failed to pretty-print logs for prompt, falling back to compact form", e);
            try {
                return objectMapper.writeValueAsString(logs);
            } catch (JsonProcessingException ex) {
                throw new IllegalStateException("Cannot serialise log entries to JSON", ex);
            }
        }
    }

    private Map<String, String> computeLevelCounts(List<LogEntry> logs) {
        return logs.stream()
                .collect(Collectors.groupingBy(
                        e -> e.getLevel() != null ? e.getLevel().toUpperCase() : "UNKNOWN",
                        Collectors.collectingAndThen(Collectors.counting(), Object::toString)
                ));
    }

    private String formatLevelCounts(Map<String, String> counts) {
        return counts.entrySet().stream()
                .map(e -> e.getKey() + "=" + e.getValue())
                .collect(Collectors.joining(", "));
    }
}
