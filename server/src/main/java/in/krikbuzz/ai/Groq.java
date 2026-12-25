package in.krikbuzz.ai;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
final class Groq implements LanguageModel {
    private static final URI ENDPOINT = URI.create("https://api.groq.com/openai/v1/chat/completions");
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private final JsonMapper json;
    private final String key;
    private final String model;

    Groq(JsonMapper json, @Value("${GROQ_API_KEY:}") String key,
         @Value("${GROQ_MODEL:openai/gpt-oss-20b}") String model) {
        this.json = json;
        this.key = key;
        this.model = model;
    }

    @Override
    public JsonNode generate(String instruction, Object data) throws Exception {
        if (key.isBlank()) throw new IllegalStateException("Provider unavailable");
        var body = Map.of("model", model, "temperature", 0, "max_completion_tokens", 1024,
                "reasoning_effort", "low", "include_reasoning", false,
                "response_format", Map.of("type", "json_object"),
                "messages", List.of(Map.of("role", "system", "content", instruction),
                        Map.of("role", "user", "content", json.writeValueAsString(data))));
        var request = HttpRequest.newBuilder(ENDPOINT).timeout(Duration.ofSeconds(5))
                .header("Authorization", "Bearer " + key).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) throw new IllegalStateException("Provider HTTP " + response.statusCode());
        var choice = json.readTree(response.body()).path("choices").path(0);
        if (!"stop".equals(choice.path("finish_reason").asString(""))) throw new IllegalStateException();
        return json.readTree(choice.path("message").path("content").asString());
    }
}
