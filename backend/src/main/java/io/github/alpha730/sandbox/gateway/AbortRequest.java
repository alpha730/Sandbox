package io.github.alpha730.sandbox.gateway;

import io.github.alpha730.sandbox.core.JsonField;
import io.github.alpha730.sandbox.llm.LLMError;
import io.github.alpha730.sandbox.llm.ModelFormatError;

import java.util.List;
import java.util.Optional;

/**
 * The validated body of {@code POST /runs/{id}/abort} (design §4.8), and the exception the engine
 * gets for it, so the run ends exactly as a C++ run whose client threw it.
 */
public record AbortRequest(String reason, String message, int attempts, String providerMessage, String failedGeneration) {

    private static final List<String> REASONS = List.of("model_format_error", "llm_error", "agent_error");

    public static AbortRequest parse(JsonField body) {
        return Fields.read(() -> {
            body.requireObject();
            body.allowOnly(List.of("reason", "message", "detail"));
            final JsonField reasonField = body.at("reason");
            final String reason = reasonField.asNonEmptyString();
            if (!REASONS.contains(reason)) {
                reasonField.fail("must be \"model_format_error\", \"llm_error\" or \"agent_error\"");
            }
            final String message = Fields.present(body, "message").map(JsonField::asString).orElse("");
            final Optional<JsonField> detail = Fields.present(body, "detail");
            int attempts = 1;
            String provider = "";
            String generation = "";
            if (detail.isPresent()) {
                final JsonField d = detail.get();
                d.requireObject();
                d.allowOnly(List.of("attempts", "provider_message", "failed_generation"));
                attempts = (int) Fields.intOr(d, "attempts", 1, 1, 100);
                provider = Fields.present(d, "provider_message").map(JsonField::asString).orElse("");
                generation = Fields.present(d, "failed_generation").map(JsonField::asString).orElse("");
            }
            return new AbortRequest(reason, message, attempts, provider, generation);
        });
    }

    /** model_format_error -> ModelFormatError; llm_error -> LLMError(message); agent_error -> LLMError("agent error: " + message). */
    public LLMError toError() {
        return switch (reason) {
            case "model_format_error" -> new ModelFormatError(providerMessage.isEmpty() ? message : providerMessage, failedGeneration, attempts);
            case "llm_error" -> new LLMError(message);
            default -> new LLMError("agent error: " + message);
        };
    }
}
