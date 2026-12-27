package in.krikbuzz.ai;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;

class HostedModelTest {
    @Test void keepsCredentialsAndReasoningOptionsSeparate() {
        var config = new HostedSettings("cloudflare","unused","unused","a".repeat(32),"","@cf/google/gemma-4-26b-a4b-it");
        assertThat(config.enabled()).isFalse();
        assertThatThrownBy(config::authorization).isInstanceOf(IllegalStateException.class);
        var cf = new HostedModel(JsonMapper.builder().build(),config);
        assertThat(config.endpoint.getHost()).isEqualTo("api.cloudflare.com");
        assertThat(cf.payload("JSON","test")).doesNotContainKeys("reasoning_effort","include_reasoning")
                .containsEntry("model","@cf/google/gemma-4-26b-a4b-it");
        var groq = new HostedSettings("groq","","openai/gpt-oss-20b","","unused","");
        assertThat(groq.enabled()).isFalse();
        assertThat(new HostedModel(JsonMapper.builder().build(),groq).payload("JSON","test"))
                .containsEntry("reasoning_effort","low");
    }

    @Test void missingKeyDoesNotSpendTheInteractiveAllowance() {
        var settings = new HostedSettings("groq","","openai/gpt-oss-20b","","","");
        var budget = org.mockito.Mockito.mock(InteractiveBudget.class);
        var service = new AiService(new HostedModel(new JsonMapper(), settings), budget);
        try {
            assertThatThrownBy(() -> service.request(AiService.Work.MODERATION, "test", "test"))
                    .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
            org.mockito.Mockito.verifyNoInteractions(budget);
        } finally {
            service.stop();
        }
    }

    @Test void graniteIsOptIn() {
        String model = "@cf/ibm-granite/granite-4.0-h-micro";
        var settings = new HostedSettings("cloudflare","","","a".repeat(32),"",model);
        assertThat(new HostedModel(JsonMapper.builder().build(),settings).payload("JSON","test"))
                .containsEntry("model", model).doesNotContainKey("reasoning_effort");
        assertThatIllegalArgumentException().isThrownBy(() ->
                new HostedSettings("cloudflare","","","a".repeat(32),"","unknown"));
    }

    @Test void rejectsInvalidAccountAndProvider() {
        assertThatIllegalArgumentException().isThrownBy(() -> new HostedSettings("cloudflare","","","bad","",""));
        assertThatIllegalArgumentException().isThrownBy(() -> new HostedSettings("other","","","","",""));
    }
}
