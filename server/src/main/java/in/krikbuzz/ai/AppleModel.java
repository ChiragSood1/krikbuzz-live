package in.krikbuzz.ai;

import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Optional local provider. The executable path is operator-controlled and takes no arguments. */
@Component
@Primary
@ConditionalOnProperty(name = "APPLE_MODEL_EXECUTABLE")
final class AppleModel implements LanguageModel {
    private final JsonMapper json;
    private final String executable;

    AppleModel(JsonMapper json, @Value("${APPLE_MODEL_EXECUTABLE}") String executable) {
        this.json = json;
        this.executable = executable;
    }

    @Override
    public JsonNode generate(String instruction, Object data) throws Exception {
        var builder = new ProcessBuilder(executable).redirectError(ProcessBuilder.Redirect.DISCARD);
        builder.environment().clear();
        var child = builder.start();
        try {
            try (var input = child.getOutputStream()) {
                json.writeValue(input, Map.of("instruction", instruction, "input", json.writeValueAsString(data)));
            }
            if (!child.waitFor(5500, TimeUnit.MILLISECONDS) || child.exitValue() != 0)
                throw new IllegalStateException("Local model unavailable");
            try (var output = child.getInputStream()) {
                return json.readTree(output.readNBytes(4096));
            }
        } finally {
            child.destroyForcibly();
        }
    }
}
