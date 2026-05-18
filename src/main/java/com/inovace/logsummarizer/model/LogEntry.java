package com.inovace.logsummarizer.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Represents a single log entry submitted for analysis.
 *
 * <p>Fields are kept flexible (additional unknown fields are ignored)
 * so the endpoint can accept logs from various services without schema rigidity.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class LogEntry {

    @NotBlank(message = "timestamp is required")
    private String timestamp;

    @NotBlank(message = "level is required")
    private String level;

    @NotBlank(message = "service is required")
    private String service;

    @NotNull(message = "message is required")
    private String message;

    /**
     * Optional trace/correlation ID for grouping related log lines.
     * Not validated — many services omit this.
     */
    private String traceId;

    /**
     * Optional host/pod/instance identifier.
     */
    private String host;
}
