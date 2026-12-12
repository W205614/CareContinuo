package app.carecontinuo.agent;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
class AgentClient {
    private final JsonMapper json;
    private final URI endpoint;
    private final String serviceKey;
    private final io.micrometer.core.instrument.Counter timeouts;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    AgentClient(JsonMapper json, io.micrometer.core.instrument.MeterRegistry metrics,
                @Value("${CARE_AGENT_URL:http://localhost:8000}") String baseUrl,
                @Value("${care.agent.key-file:}") String keyFile) throws IOException {
        this.json = json;
        serviceKey = keyFile.isBlank() ? "" : Files.readString(Path.of(keyFile)).strip();
        if (!keyFile.isBlank() && serviceKey.length() < 32) throw new IllegalStateException("Invalid Agent service key");
        timeouts = metrics.counter("care.agent.timeouts");
        endpoint = URI.create(baseUrl).resolve("/internal/v1/followup-drafts");
    }

    Outcome call(ExtractionRequest request) {
        try {
            var builder = HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(55))
                    .header("Content-Type", "application/json");
            if (!serviceKey.isBlank()) builder.header("Authorization", "Bearer " + serviceKey);
            var invocation = builder.POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(request))).build();
            var response = http.send(invocation, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                if (response.statusCode() == 504) timeouts.increment();
                var body = json.readTree(response.body());
                var attempt = body.path("attempt");
                return new Outcome(null, failure(body, response.statusCode()),
                        attempt.isObject() ? json.treeToValue(attempt, Attempt.class) : null);
            }
            var result = json.readValue(response.body(), ServiceResult.class);
            return new Outcome(new Extraction(result.model(), result.candidates(), result.conflicts()), null, result.attempt());
        } catch (HttpTimeoutException failure) {
            timeouts.increment();
            return new Outcome(null, "MODEL_TIMEOUT", null);
        } catch (IOException failure) {
            return new Outcome(null, "AGENT_UNREACHABLE", null);
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            return new Outcome(null, "MODEL_INTERRUPTED", null);
        } catch (JacksonException failure) {
            return new Outcome(null, "MODEL_INVALID_OUTPUT", null);
        }
    }

    private static String failure(JsonNode body, int status) {
        if (status == 504) return "MODEL_TIMEOUT";
        String detail = body.path("detail").asString("");
        if (List.of("MODEL_AUTHENTICATION_FAILED", "MODEL_PERMISSION_DENIED", "MODEL_UNAVAILABLE", "MODEL_REQUEST_FAILED",
                "MODEL_QUOTA_OR_RATE_LIMIT", "MODEL_CONNECTION_FAILED", "MODEL_INVALID_OUTPUT", "MODEL_NO_USABLE_OUTPUT",
                "MODEL_SOURCE_MISMATCH", "MODEL_DATE_MISMATCH", "MODEL_KEY_UNAVAILABLE", "SOURCE_TOO_LARGE").contains(detail)) return detail;
        return "AGENT_REQUEST_FAILED";
    }

    record ExtractionRequest(long jobId, int sourceVersion, List<Fragment> fragments) { }
    record Fragment(long id, long versionId, Integer pageNumber, int lineNumber, String excerpt) { }
    record Outcome(Extraction result, String failure, Attempt attempt) { }
    record ServiceResult(String model, List<Candidate> candidates, List<Conflict> conflicts, Attempt attempt) { }
    record Attempt(String requestedModel, String returnedModel, String requestId, long elapsedMs, Usage usage) { }
    record Usage(int inputTokens, int outputTokens, Integer cachedInputTokens, Integer cacheWriteTokens, Integer reasoningTokens) { }
    record Extraction(String model, List<Candidate> candidates, List<Conflict> conflicts) { }
    record Candidate(String kind, String title, String instructions, LocalDate dueDate, List<Reference> references) { }
    record Conflict(String reason, List<Reference> references) { }
    record Reference(long segmentId, String quote) { }
}
