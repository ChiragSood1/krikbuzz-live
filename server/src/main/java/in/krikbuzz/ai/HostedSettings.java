package in.krikbuzz.ai;

import java.net.URI;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
final class HostedSettings {
    final URI endpoint;
    final String model;
    final boolean cloudflare;
    private final String token;

    HostedSettings(@Value("${AI_PROVIDER:groq}") String provider, @Value("${GROQ_API_KEY:}") String key,
                   @Value("${GROQ_MODEL:openai/gpt-oss-20b}") String groqModel,
                   @Value("${CF_ACCOUNT_ID:}") String account, @Value("${CF_AI_TOKEN:}") String cfKey,
                   @Value("${CF_MODEL:@cf/google/gemma-4-26b-a4b-it}") String cfModel) {
        cloudflare = "cloudflare".equals(provider);
        if (cloudflare) {
            if (!account.matches("[a-fA-F0-9]{32}")) throw new IllegalArgumentException("Invalid CF_ACCOUNT_ID");
            endpoint = URI.create("https://api.cloudflare.com/client/v4/accounts/" + account + "/ai/v1/chat/completions");
            if (!java.util.Set.of("@cf/google/gemma-4-26b-a4b-it",
                    "@cf/ibm-granite/granite-4.0-h-micro").contains(cfModel))
                throw new IllegalArgumentException("Unknown CF_MODEL");
            model = cfModel;
            token = cfKey;
        } else {
            if (!"groq".equals(provider)) throw new IllegalArgumentException("Unknown AI_PROVIDER");
            endpoint = URI.create("https://api.groq.com/openai/v1/chat/completions");
            model = groqModel;
            token = key;
        }
    }

    boolean enabled() { return !token.isBlank(); }

    String authorization() {
        if (!enabled()) throw new IllegalStateException("Provider unavailable");
        return "Bearer " + token;
    }
}
