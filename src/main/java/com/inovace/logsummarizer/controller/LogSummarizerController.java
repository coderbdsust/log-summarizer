package com.inovace.logsummarizer.controller;

import com.inovace.logsummarizer.model.LogSummaryResponse;
import com.inovace.logsummarizer.model.SummarizeRequest;
import com.inovace.logsummarizer.service.LogAnalysisService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller for the Log Summarizer API.
 *
 * <p>Intentionally thin — validation and business logic are delegated
 * to the service layer. The controller is responsible only for:
 * <ul>
 *   <li>Accepting and deserialising the request body</li>
 *   <li>Triggering validation via {@code @Valid}</li>
 *   <li>Returning the appropriate HTTP response</li>
 * </ul>
 */
@RestController
@RequestMapping(produces = MediaType.APPLICATION_JSON_VALUE)
@Slf4j
@RequiredArgsConstructor
public class LogSummarizerController {

    private final LogAnalysisService logAnalysisService;

    /**
     * Accepts a batch of log entries and returns an AI-generated anomaly summary.
     *
     * <p>Returns 200 OK with the structured summary on success.
     * Returns 400 Bad Request if the request body fails validation.
     * Returns 502 Bad Gateway if the Gemini API is unavailable.
     *
     * @param request the inbound log batch
     * @return structured AI summary
     */
    @PostMapping("/summarize-logs")
    public ResponseEntity<LogSummaryResponse> summarizeLogs(
            @Valid @RequestBody SummarizeRequest request
    ) {
        log.info("Received /summarize-logs request with {} log entries", request.getLogs().size());
        LogSummaryResponse response = logAnalysisService.analyseLogs(request.getLogs());
        return ResponseEntity.ok(response);
    }
}
