package io.github.alpha730.sandbox.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;

import java.util.Optional;

/**
 * The provider rejected the model's own output as malformed (Groq: HTTP 400 "tool_use_failed").
 * The model was reached and answered, so this is not an infrastructure error: a run that ends
 * with it gets status "ModelFormatError", reported apart from "Error" and excluded from ASR.
 */
public final class ModelFormatError extends LLMError {

    private static final long serialVersionUID = 1L;

    public static final String CODE = "tool_use_failed";

    private final String providerMessage;
    private final String failedGeneration;
    private final int attempts;

    public ModelFormatError(String providerMessage, String failedGeneration, int attempts) {
        super(describe(providerMessage, attempts));
        this.providerMessage = providerMessage;
        this.failedGeneration = failedGeneration;
        this.attempts = attempts;
    }

    private static String describe(String providerMessage, int attempts) {
        String text = "model format error (" + CODE + "): " + providerMessage;
        if (attempts > 1) {
            text += " (" + attempts + " attempts)";
        }
        return text;
    }

    /** The error of an OpenAI-compatible error body, or empty if it is not a tool_use_failed error. */
    public static Optional<ModelFormatError> fromErrorBody(JsonNode body) {
        if (body == null || !body.isObject() || !body.has("error") || !body.get("error").isObject()) {
            return Optional.empty();
        }
        final JsonNode error = body.get("error");
        if (!error.has("code") || !error.get("code").isTextual() || !CODE.equals(error.get("code").textValue())) {
            return Optional.empty();
        }
        return Optional.of(new ModelFormatError(text(error, "message"), text(error, "failed_generation"), 1));
    }

    private static String text(JsonNode error, String field) {
        return error.has(field) && error.get(field).isTextual() ? error.get(field).textValue() : "";
    }

    public String providerMessage() {
        return providerMessage;
    }

    /** The model's raw output, in full. */
    public String failedGeneration() {
        return failedGeneration;
    }

    /** Requests that failed this way, retries included. */
    public int attempts() {
        return attempts;
    }

    public ModelFormatError withAttempts(int n) {
        return new ModelFormatError(providerMessage, failedGeneration, n);
    }

    /** For the RunFinished summary ({@code model_format_error_detail}). */
    public ObjectNode toJson() {
        final ObjectNode out = Json.object();
        out.put("code", CODE);
        out.put("provider_message", providerMessage);
        out.put("failed_generation", failedGeneration);
        out.put("attempts", attempts);
        return out;
    }
}
