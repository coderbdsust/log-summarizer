# Log Summarizer — AI-Powered Log Anomaly Summarizer

A production-ready Spring Boot microservice that accepts a batch of application logs and uses **Google Gemini** to identify anomalies, detect causal relationships between service failures, and return a structured, human-readable summary with actionable recommendations.

---

## Table of Contents

- [Architecture Overview](#architecture-overview)
- [Getting Started](#getting-started)
  - [Prerequisites](#prerequisites)
  - [Run with Docker (Recommended)](#run-with-docker-recommended)
  - [Run Locally (without Docker)](#run-locally-without-docker)
- [API Reference](#api-reference)
- [Testing with curl](#testing-with-curl)
- [Design Choices & Trade-offs](#design-choices--trade-offs)
- [The Engineered Prompt](#the-engineered-prompt)

---

## Architecture Overview

```
POST /summarize-logs
        │
        ▼
LogSummarizerController   ← Input validation (@Valid, Bean Validation)
        │
        ▼
LogAnalysisService        ← Orchestration: prompt → API call → parse → enrich
        │
   ┌────┴────────────┐
   ▼                 ▼
PromptBuilder     GeminiClient       ← WebClient (non-blocking HTTP)
(prompt engineering)   │
                        ▼
               Google Gemini API
               (gemini-3-flash-preview)
```

**Key design decisions:**

- **Separation of concerns**: `PromptBuilder`, `GeminiClient`, and `LogAnalysisService` each have a single, well-defined responsibility.
- **WebClient (reactive HTTP)**: Used for non-blocking I/O when calling Gemini — Spring's `RestTemplate` would block a thread per request under load.
- **RFC 7807 Problem Details**: All error responses conform to the standard, making API consumers' error handling predictable.
- **`responseMimeType: "application/json"`**: Gemini 3 Flash supports native JSON mode, which dramatically reduces malformed responses. Markdown fence stripping is still applied as a defensive fallback.
- **Temperature 0.2**: Deliberately low for diagnostic tooling — we want deterministic, factual output, not creative variation.

---

## Getting Started

### Prerequisites

- **Google Gemini API Key** — obtain one free at [Google AI Studio](https://aistudio.google.com/app/apikey)
- **Docker** (recommended) — Docker Desktop 4.x+ / Docker Engine 24+
- **OR** Java 21+ and Maven 3.9+

---

### Run with Docker (Recommended)

```bash
# 1. Clone the repository
git clone https://github.com/your-username/log-summarizer.git
cd log-summarizer

# 2. Set your Gemini API key
export GEMINI_API_KEY=your_api_key_here

# 3. Build and start
docker-compose up --build

# The service will be available at http://localhost:8081
```

---

### Run Locally (without Docker)

```bash
# 1. Clone and enter directory
git clone https://github.com/your-username/log-summarizer.git
cd log-summarizer

# 2. Set your API key as an environment variable
export GEMINI_API_KEY=your_api_key_here

# 3. Build
mvn clean package -DskipTests

# 4. Run
java -jar target/log-summarizer-1.0.0.jar

# The service will be available at http://localhost:8081
```

---

## API Reference

### `POST /summarize-logs`

Accepts a batch of log entries and returns an AI-generated anomaly analysis.

**Request Body:**
```json
{
  "logs": [
    {
      "timestamp": "2025-10-15T10:00:05Z",
      "level": "ERROR",
      "service": "payment-service",
      "message": "Database connection timed out after 3001ms",
      "traceId": "abc-123",
      "host": "pod-payment-7d8f"
    }
  ]
}
```

| Field       | Type   | Required | Description                                      |
|-------------|--------|----------|--------------------------------------------------|
| `timestamp` | string | ✅       | ISO 8601 timestamp                               |
| `level`     | string | ✅       | Log level: `ERROR`, `WARN`, `INFO`, `DEBUG`      |
| `service`   | string | ✅       | Name of the originating service                  |
| `message`   | string | ✅       | The log message text                             |
| `traceId`   | string | ❌       | Optional trace/correlation ID                    |
| `host`      | string | ❌       | Optional pod/host identifier                     |

**Constraints:** Maximum 500 log entries per request.

---

**Response Body (200 OK):**
```json
{
  "summary": "A database connection pool exhaustion in 'payment-service' is causing a cascading failure across the checkout system, as evidenced by the api-gateway circuit breaker opening after consecutive failures.",
  "key_error_signatures": [
    "Database connection timed out after 3001ms",
    "Failed to process payment due to upstream service unavailability",
    "Circuit breaker opened for payment-service after 5 consecutive failures"
  ],
  "recommendation": "Immediately investigate the database connection pool configuration for payment-service (current max: 20 connections). Check for long-running transactions or a spike in query latency in the DB monitoring dashboard. Consider temporarily increasing the pool size or shedding non-critical load.",
  "severity": "CRITICAL",
  "affected_services": ["payment-service", "api-gateway", "auth-service"],
  "analysed_log_count": 8
}
```

| Field                  | Type            | Description                                                      |
|------------------------|-----------------|------------------------------------------------------------------|
| `summary`              | string          | 2–4 sentence root cause hypothesis                               |
| `key_error_signatures` | string[]        | Recurring error patterns identified                              |
| `recommendation`       | string          | Actionable steps for the on-call engineer                        |
| `severity`             | string          | `INFO` \| `WARNING` \| `CRITICAL`                               |
| `affected_services`    | string[]        | Services implicated as root-cause candidates                     |
| `analysed_log_count`   | integer         | Server-side count of entries analysed (not LLM-generated)        |

---

**Error Responses:**

| Status | Condition                                              |
|--------|--------------------------------------------------------|
| `400`  | Validation failure (missing fields, empty logs array)  |
| `429`  | Gemini API rate limit exceeded                         |
| `502`  | Gemini API unavailable or returned unexpected response |
| `500`  | Internal server error                                  |

All errors follow [RFC 7807 Problem Details](https://www.rfc-editor.org/rfc/rfc7807) format.

---

## Testing with curl

```bash
# Using the provided sample request file
curl -X POST http://localhost:8081/summarize-logs \
  -H "Content-Type: application/json" \
  -d @sample-request.json | jq .

# Or inline
curl -X POST http://localhost:8081/summarize-logs \
  -H "Content-Type: application/json" \
  -d '{
    "logs": [
      {
        "timestamp": "2025-10-15T10:00:01Z",
        "level": "ERROR",
        "service": "payment-service",
        "message": "Database connection timed out after 3001ms"
      },
      {
        "timestamp": "2025-10-15T10:00:03Z",
        "level": "ERROR",
        "service": "payment-service",
        "message": "Failed to process payment due to upstream service unavailability"
      },
      {
        "timestamp": "2025-10-15T10:00:08Z",
        "level": "ERROR",
        "service": "api-gateway",
        "message": "Circuit breaker opened for payment-service after 5 consecutive failures"
      }
    ]
  }' | jq .
```

**Test validation (expect 400):**
```bash
curl -X POST http://localhost:8081/summarize-logs \
  -H "Content-Type: application/json" \
  -d '{"logs": [{"level": "ERROR"}]}' | jq .
```

---

## Design Choices & Trade-offs

### Why Spring Boot (Java) over PHP?
The Gemini integration requires a non-blocking HTTP client for acceptable throughput under concurrency. Spring WebFlux's `WebClient` handles this natively. While Laravel has async options (Octane/Swoole), the JVM's thread model and Spring's mature reactive stack are a more natural fit for this use case.

### Why `gemini-3-flash-preview` (Gemini 3 Flash)?
Gemini 3 Flash is the latest generation Flash model from Google DeepMind, delivering frontier-class intelligence at Flash-level latency and a fraction of Pro cost. For a log analysis tool called frequently under load, this is the ideal balance — it matches Gemini 3 Pro's reasoning depth on structured extraction and agentic tasks while keeping p99 response time low. The `gemini-3-flash-preview` model string is the current API identifier for this model.

### Why not `gemini-3-flash` stable?
As of May 2026, Gemini 3 Flash is available under the `gemini-3-flash-preview` model code. When a stable alias is released, only the `application.yml` value needs updating — no code changes required.

### Why cap at 500 log entries?
Gemini 3 Flash has a 1M token context window, but larger prompts increase latency non-linearly. 500 entries with typical log message lengths fits comfortably within ~50K tokens, keeping p99 response time under 10 seconds. Callers with larger batches should chunk and call in parallel.

### Trade-off: Synchronous API call
The current implementation is synchronous (blocking `WebClient.block()`). For a production system under heavy load, the endpoint should be made reactive end-to-end (`Mono<ResponseEntity<...>>`). The synchronous approach was chosen here for readability — the reactive refactor is a thin change to the controller and service signatures.

---

## The Engineered Prompt

The full prompt template (with variables expanded for a real request) is shown below. This is the exact text submitted to the Gemini API.

```
You are a Senior Site Reliability Engineer (SRE) with deep expertise in distributed systems, log analysis, and incident investigation. You are precise, concise, and your analysis is always actionable.

## TASK
Analyse the batch of application logs provided below. Your goal is to:
1. Identify recurring errors, anomalies, and unusual patterns across services.
2. Detect potential CAUSAL RELATIONSHIPS between events (e.g., a database connection timeout in service A causing authentication failures in service B 2 seconds later).
3. Assess the overall operational severity of the issues found.
4. Provide a concise, actionable recommendation for the on-call engineer.

## LOG BATCH STATISTICS
- Total log entries: 8
- Level distribution: ERROR=6, WARN=1, INFO=1

## LOG DATA (JSON array)
[
  {
    "timestamp": "2025-10-15T09:59:55Z",
    "level": "INFO",
    "service": "payment-service",
    "message": "Processing payment for order #8821"
  },
  ...
]

## OUTPUT REQUIREMENTS
You MUST respond with ONLY a valid JSON object. Do NOT include markdown fences, preamble, or any text outside the JSON object.

The JSON object MUST conform to this exact schema:
{
  "summary": "<string: 2-4 sentence high-level summary of the dominant issue(s). Focus on root cause hypothesis, not a list of errors.>",

  "key_error_signatures": [
    "<string: exact recurring error message pattern or signature 1>",
    "<string: exact recurring error message pattern or signature 2>"
  ],

  "recommendation": "<string: 1-3 concrete, actionable steps for the on-call engineer. Be specific — name the service, metric, or component to investigate.>",

  "severity": "<string: exactly one of: INFO | WARNING | CRITICAL. Use CRITICAL if data loss, payment failures, or complete service outage is indicated. Use WARNING if degraded performance or partial failures are indicated. Use INFO if the logs contain only non-urgent anomalies or isolated errors.>",

  "affected_services": [
    "<string: service name 1>",
    "<string: service name 2>"
  ]
}

## CONSTRAINTS
- Do NOT reproduce raw log lines verbatim in your response.
- Do NOT speculate beyond what the log data supports.
- If the logs contain no anomalies or are all INFO-level noise, set severity to "INFO" and state that clearly in the summary.
- The "affected_services" array must only contain service names that appear in the log data.
```

**Prompt engineering decisions explained:**

1. **SRE persona framing** — "Senior SRE" grounds the model in operational expertise, yielding more precise diagnostic language compared to a generic "assistant" persona.
2. **Explicit JSON schema in the prompt** — Providing the exact field names eliminates hallucinated keys. `responseMimeType: "application/json"` at the API level reinforces this.
3. **Causal relationship instruction** — Explicitly asking for causal chains (not just error lists) is the key differentiator. Without this, models default to listing errors; with it, they reason about cascade patterns.
4. **Severity calibration with examples** — Defining `CRITICAL`/`WARNING`/`INFO` with operational context (payment failures, data loss) ensures the field is usable for downstream alerting routing.
5. **Negative constraints** — "Do NOT reproduce raw log lines" prevents padding. "Do NOT speculate beyond the data" reduces hallucination.
6. **Log batch statistics header** — Providing pre-computed level counts allows the model to immediately contextualise the severity landscape without counting entries itself, reducing cognitive load and improving consistency.
