package com.inovace.logsummarizer.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.inovace.logsummarizer.exception.GeminiApiException;
import com.inovace.logsummarizer.model.GeminiApiModels;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import java.util.List;

/**
 * Low-level HTTP client for the Google Gemini generateContent API.
 *
 * <p>Responsibilities:
 * <ul>
 *   <li>Construct the Gemini request envelope</li>
 *   <li>Handle HTTP-level errors and map them to {@link GeminiApiException}</li>
 *   <li>Extract the raw text content from the response</li>
 * </ul>
 *
 * <p>This class deliberately knows nothing about log analysis — that concern
 * belongs to {@link LogAnalysisService}. The single responsibility here is
 * "send a prompt, get a text response".
 */
@Component
@Slf4j
public class GeminiClient {

    private final WebClient webClient;
    private final ObjectMapper objectMapper;
    private final String apiKey;
    private final int maxOutputTokens;
    private final double temperature;

    public GeminiClient(
            @Qualifier("geminiWebClient") WebClient webClient,
            ObjectMapper objectMapper,
            @Value("${gemini.api.key}") String apiKey,
            @Value("${gemini.api.max-output-tokens:2048}") int maxOutputTokens,
            @Value("${gemini.api.temperature:0.2}") double temperature
    ) {
        this.webClient = webClient;
        this.objectMapper = objectMapper;
        this.apiKey = apiKey;
        this.maxOutputTokens = maxOutputTokens;
        this.temperature = temperature;
    }

    /**
     * Sends a prompt to Gemini and returns the raw text of the first candidate's response.
     *
     * @param prompt the full prompt string
     * @return the LLM's raw text response
     * @throws GeminiApiException on any API or parsing error
     */
    public String generateContent(String prompt) {
        GeminiApiModels.GenerateContentRequest request = buildRequest(prompt);

        log.debug("Sending prompt to Gemini ({} chars)", prompt.length());

        try {
            GeminiApiModels.GenerateContentResponse response = webClient.post()
                    .uri(uriBuilder -> uriBuilder.queryParam("key", apiKey).build())
                    .bodyValue(request)
                    .retrieve()
                    .bodyToMono(GeminiApiModels.GenerateContentResponse.class)
                    .block();

            return extractText(response);

        } catch (WebClientResponseException ex) {
            log.error("Gemini API HTTP error [status={}, body={}]",
                    ex.getStatusCode(), ex.getResponseBodyAsString());
            throw new GeminiApiException(
                    "Gemini API returned HTTP " + ex.getStatusCode().value(), ex.getStatusCode().value());
        } catch (Exception ex) {
            log.error("Unexpected error calling Gemini API: {}", ex.getMessage(), ex);
            throw new GeminiApiException("Failed to communicate with Gemini API: " + ex.getMessage(), ex);
        }
    }

    private GeminiApiModels.GenerateContentRequest buildRequest(String prompt) {
        return GeminiApiModels.GenerateContentRequest.builder()
                .contents(List.of(
                        GeminiApiModels.Content.builder()
                                .parts(List.of(
                                        GeminiApiModels.Part.builder()
                                                .text(prompt)
                                                .build()
                                ))
                                .build()
                ))
                .generationConfig(
                        GeminiApiModels.GenerationConfig.builder()
                                .maxOutputTokens(maxOutputTokens)
                                .temperature(temperature)
                                // Request JSON MIME type — Gemini 1.5 Flash supports this
                                .responseMimeType("application/json")
                                .build()
                )
                .build();
    }

    private String extractText(GeminiApiModels.GenerateContentResponse response) {
        if (response == null) {
            throw new GeminiApiException("Gemini returned a null response body", 0);
        }

        // Check for content safety blocks
        if (response.getPromptFeedback() != null
                && response.getPromptFeedback().getBlockReason() != null) {
            throw new GeminiApiException(
                    "Gemini blocked the prompt: " + response.getPromptFeedback().getBlockReason(),
                    HttpStatus.BAD_REQUEST.value()
            );
        }

        if (response.getCandidates() == null || response.getCandidates().isEmpty()) {
            throw new GeminiApiException("Gemini returned no candidates in response", 0);
        }

        GeminiApiModels.Candidate candidate = response.getCandidates().get(0);

        if (candidate.getContent() == null
                || candidate.getContent().getParts() == null
                || candidate.getContent().getParts().isEmpty()) {
            throw new GeminiApiException(
                    "Gemini candidate has no content parts (finishReason=" + candidate.getFinishReason() + ")", 0);
        }

        String text = candidate.getContent().getParts().get(0).getText();
        log.debug("Gemini raw response ({} chars): {}", text != null ? text.length() : 0, text);
        return text;
    }
}
