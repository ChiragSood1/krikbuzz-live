package in.krikbuzz.ai;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;

class HostedModelTest {
    @Test void keepsCredentialsAndReasoningOptionsSeparate() {
        var config = new HostedSettings("cloudflare","unused","unused","a".repeat(32),"");
        assertThat(config.enabled()).isFalse();
        assertThatThrownBy(config::authorization).isInstanceOf(IllegalStateException.class);
        var cf = new HostedModel(JsonMapper.builder().build(),config);
        assertThat(config.endpoint.getHost()).isEqualTo("api.cloudflare.com");
        assertThat(cf.payload("JSON","test")).doesNotContainKeys("reasoning_effort","include_reasoning")
                .containsEntry("model","@cf/google/gemma-4-26b-a4b-it");
        var groq = new HostedSettings("groq","","openai/gpt-oss-20b","","unused");
        assertThat(groq.enabled()).isFalse();
        assertThat(new HostedModel(JsonMapper.builder().build(),groq).payload("JSON","test"))
                .containsEntry("reasoning_effort","low");
    }

    @Test void rejectsInvalidAccountAndProvider() {
        assertThatIllegalArgumentException().isThrownBy(() -> new HostedSettings("cloudflare","","","bad",""));
        assertThatIllegalArgumentException().isThrownBy(() -> new HostedSettings("other","","","",""));
    }
}
