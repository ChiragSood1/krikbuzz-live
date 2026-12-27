package in.krikbuzz.ai;

import java.util.HashMap;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
final class HostedModel implements LanguageModel {
    private static final Logger log = LoggerFactory.getLogger(HostedModel.class);
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private final JsonMapper json;
    private final HostedSettings settings;

    HostedModel(JsonMapper json, HostedSettings settings) {
        this.json = json;
        this.settings = settings;
    }

    boolean enabled() { return settings.enabled(); }

    Map<String,Object> payload(String instruction, Object data) {
        return payload(settings.model, instruction, data);
    }

    Map<String,Object> payload(String model, String instruction, Object data) {
        var body = new HashMap<String,Object>();
        body.put("model", model);
        body.put("temperature", 0);
        body.put("max_completion_tokens", 1024);
        if (!settings.cloudflare && model.contains("gpt-oss")) {
            body.put("reasoning_effort", "low");
            body.put("include_reasoning", false);
        }
        body.put("response_format", Map.of("type", "json_object"));
        body.put("messages", List.of(Map.of("role", "system", "content", instruction),
                Map.of("role", "user", "content", json.writeValueAsString(data))));
        return body;
    }

    @Override
    public JsonNode generate(String instruction, Object data) throws Exception {
        return generate(null, instruction, data);
    }

    JsonNode generate(AiService.Work job, String instruction, Object data) throws Exception {
        String model = settings.modelFor(job);
        String body = json.writeValueAsString(payload(model, instruction, data));
        HttpResponse<String> response = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            var request = HttpRequest.newBuilder(settings.endpoint).timeout(Duration.ofSeconds(5))
                    .header("Authorization", settings.authorization()).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build();
            response = http.send(request, HttpResponse.BodyHandlers.ofString());
            int code = response.statusCode();
            if (code == 200) break;
            log.warn("AI provider={} model={} job={} HTTP {}",
                    settings.cloudflare ? "cloudflare" : "groq", model, job, code);
            if (attempt == 0 && (code == 429 || code >= 500)) {
                long waitMs = retryAfterMs(response);
                if (waitMs > 0) Thread.sleep(waitMs);
                continue;
            }
            throw new IllegalStateException("Provider HTTP " + code);
        }
        var result = json.readTree(response.body());
        var usage = result.path("usage");
        if (usage.isObject()) log.info(
                "AI tokens provider={} model={} job={} prompt={} completion={}",
                settings.cloudflare ? "cloudflare" : "groq", model, job,
                usage.path("prompt_tokens").asInt(-1), usage.path("completion_tokens").asInt(-1));
        var choice = result.path("choices").path(0);
        if (!"stop".equals(choice.path("finish_reason").asString(""))) {
            log.warn("AI provider={} model={} job={} finish_reason={}",
                    settings.cloudflare ? "cloudflare" : "groq", model, job,
                    choice.path("finish_reason").asString("missing"));
            throw new IllegalStateException();
        }
        return json.readTree(choice.path("message").path("content").asString());
    }

    private static long retryAfterMs(HttpResponse<String> response) {
        return response.headers().firstValue("retry-after").map(v -> {
            try { return Math.min(1500L, Math.max(0L, (long) (Double.parseDouble(v.trim()) * 1000))); }
            catch (NumberFormatException ignored) { return 400L; }
        }).orElse(400L);
    }
}
