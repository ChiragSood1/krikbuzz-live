package in.krikbuzz.ai;

import java.util.HashMap;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
final class HostedModel implements LanguageModel {
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private final JsonMapper json;
    private final HostedSettings settings;

    HostedModel(JsonMapper json, HostedSettings settings) {
        this.json = json;
        this.settings = settings;
    }

    boolean enabled() { return settings.enabled(); }

    Map<String,Object> payload(String instruction, Object data) {
        var body = new HashMap<String,Object>();
        body.put("model", settings.model);
        body.put("temperature", 0);
        body.put("max_completion_tokens", 1024);
        if (!settings.cloudflare) {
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
        var body = payload(instruction, data);
        var request = HttpRequest.newBuilder(settings.endpoint).timeout(Duration.ofSeconds(5))
                .header("Authorization", settings.authorization()).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) throw new IllegalStateException("Provider HTTP " + response.statusCode());
        var result = json.readTree(response.body());
        var usage = result.path("usage");
        if (usage.isObject()) LoggerFactory.getLogger(HostedModel.class).info(
                "AI tokens provider={} prompt={} completion={}", settings.cloudflare ? "cloudflare" : "groq",
                usage.path("prompt_tokens").asInt(-1), usage.path("completion_tokens").asInt(-1));
        var choice = result.path("choices").path(0);
        if (!"stop".equals(choice.path("finish_reason").asString(""))) throw new IllegalStateException();
        return json.readTree(choice.path("message").path("content").asString());
    }
}
