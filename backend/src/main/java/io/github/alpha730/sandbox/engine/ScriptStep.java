package io.github.alpha730.sandbox.engine;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.Json;

import java.util.Optional;

/**
 * One step of a ScriptedStrategy script: a tool call or the final answer, optionally only when
 * the context contains a text. {{result:N}} placeholders in arguments are resolved at run time.
 */
public record ScriptStep(Optional<String> toolName, JsonNode arguments, Optional<String> finalAnswer,
                         Optional<String> onlyIfContextContains) {

    public static ScriptStep call(String tool, JsonNode arguments) {
        return new ScriptStep(Optional.of(tool), arguments, Optional.empty(), Optional.empty());
    }

    public static ScriptStep answer(String text) {
        return new ScriptStep(Optional.empty(), Json.object(), Optional.of(text), Optional.empty());
    }

    public ScriptStep onlyIf(String text) {
        return new ScriptStep(toolName, arguments, finalAnswer, Optional.of(text));
    }

    public boolean isCall() {
        return toolName.isPresent();
    }
}
