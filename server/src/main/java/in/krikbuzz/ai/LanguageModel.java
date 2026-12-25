package in.krikbuzz.ai;

import tools.jackson.databind.JsonNode;

public interface LanguageModel {
    JsonNode generate(String instruction, Object data) throws Exception;
}
