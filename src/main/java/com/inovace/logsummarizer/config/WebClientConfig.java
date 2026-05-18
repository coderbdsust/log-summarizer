package com.inovace.logsummarizer.config;

import io.netty.channel.ChannelOption;
import io.netty.handler.timeout.ReadTimeoutHandler;
import io.netty.handler.timeout.WriteTimeoutHandler;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.ExchangeStrategies;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.netty.http.client.HttpClient;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * Configures a dedicated {@link WebClient} for Gemini API calls.
 *
 * <p>A dedicated client (rather than the auto-configured default) gives us:
 * <ul>
 *   <li>Explicit connect and read timeouts — Gemini can be slow on large prompts</li>
 *   <li>Increased codec buffer size — Gemini responses can exceed the 256KB default</li>
 *   <li>Base URL pre-set so {@code GeminiClient} stays clean</li>
 * </ul>
 */
@Configuration
public class WebClientConfig {

    @Value("${gemini.api.url}")
    private String geminiBaseUrl;

    @Value("${gemini.api.timeout-seconds:30}")
    private int timeoutSeconds;

    @Bean("geminiWebClient")
    public WebClient geminiWebClient() {
        HttpClient httpClient = HttpClient.create()
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 5_000)
                .responseTimeout(Duration.ofSeconds(timeoutSeconds))
                .doOnConnected(conn -> conn
                        .addHandlerLast(new ReadTimeoutHandler(timeoutSeconds, TimeUnit.SECONDS))
                        .addHandlerLast(new WriteTimeoutHandler(10, TimeUnit.SECONDS))
                );

        // Raise codec buffer to 4MB — Gemini responses with large JSON can exceed default 256KB
        ExchangeStrategies strategies = ExchangeStrategies.builder()
                .codecs(cfg -> cfg.defaultCodecs().maxInMemorySize(4 * 1024 * 1024))
                .build();

        return WebClient.builder()
                .baseUrl(geminiBaseUrl)
                .clientConnector(new ReactorClientHttpConnector(httpClient))
                .exchangeStrategies(strategies)
                .defaultHeader("Content-Type", "application/json")
                .build();
    }
}
