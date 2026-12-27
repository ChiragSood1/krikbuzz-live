package in.krikbuzz.ai;

import java.net.URI;
import java.util.EnumMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
final class HostedSettings {
    final URI endpoint;
    final String model;
    final boolean cloudflare;
    private final String token;
    private final Map<AiService.Work, String> overrides = new EnumMap<>(AiService.Work.class);

    HostedSettings(String provider, String key, String groqModel,
                   String account, String cfKey, String cfModel) {
        this(provider, key, groqModel, account, cfKey, cfModel, "", "", "", "");
    }

    @Autowired
    HostedSettings(@Value("${AI_PROVIDER:groq}") String provider, @Value("${GROQ_API_KEY:}") String key,
                   @Value("${GROQ_MODEL:openai/gpt-oss-20b}") String groqModel,
                   @Value("${CF_ACCOUNT_ID:}") String account, @Value("${CF_AI_TOKEN:}") String cfKey,
                   @Value("${CF_MODEL:@cf/google/gemma-4-26b-a4b-it}") String cfModel,
                   @Value("${GROQ_MODERATION_MODEL:}") String moderationModel,
                   @Value("${GROQ_COMMENTARY_MODEL:}") String commentaryModel,
                   @Value("${GROQ_QUESTION_MODEL:}") String questionModel,
                   @Value("${GROQ_SUMMARY_MODEL:}") String summaryModel) {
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
            if (!moderationModel.isBlank()) overrides.put(AiService.Work.MODERATION, moderationModel);
            if (!commentaryModel.isBlank()) overrides.put(AiService.Work.COMMENTARY, commentaryModel);
            if (!questionModel.isBlank()) overrides.put(AiService.Work.QUESTION, questionModel);
            if (!summaryModel.isBlank()) overrides.put(AiService.Work.SUMMARY, summaryModel);
        }
    }

    String modelFor(AiService.Work job) {
        return job == null ? model : overrides.getOrDefault(job, model);
    }

    boolean enabled() { return !token.isBlank(); }

    String authorization() {
        if (!enabled()) throw new IllegalStateException("Provider unavailable");
        return "Bearer " + token;
    }
}
