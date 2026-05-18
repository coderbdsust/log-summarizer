package com.inovace.logsummarizer.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Structured response returned by POST /summarize-logs.
 *
 * <p>Mirrors the JSON schema we instruct Gemini to produce,
 * so deserialization is straightforward and type-safe.
 *
 * <p>{@code analysedLogCount} and {@code serviceName} are metadata
 * we add server-side for observability — they are not LLM-generated.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class LogSummaryResponse {

    /** High-level human-readable summary of the anomalies found. */
    private String summary;

    /** List of recurring error signatures or patterns identified. */
    @JsonProperty("key_error_signatures")
    private List<String> keyErrorSignatures;

    /** Actionable recommendation for the on-call engineer. */
    private String recommendation;

    /**
     * Severity level assessed by the model: INFO, WARNING, CRITICAL.
     * Useful for alerting integrations downstream.
     */
    private String severity;

    /**
     * Services mentioned as root-cause candidates.
     * Extracted from the LLM response for structured routing.
     */
    @JsonProperty("affected_services")
    private List<String> affectedServices;

    // -------------------------------------------------------------------------
    // Server-side metadata (not sourced from the LLM)
    // -------------------------------------------------------------------------

    /** Total number of log entries analysed in this request. */
    @JsonProperty("analysed_log_count")
    private Integer analysedLogCount;
}
