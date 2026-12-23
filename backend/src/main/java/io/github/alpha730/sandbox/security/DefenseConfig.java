package io.github.alpha730.sandbox.security;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.ConfigError;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.JsonField;
import io.github.alpha730.sandbox.core.JsonFieldError;
import io.github.alpha730.sandbox.engine.ScenarioLoader;
import io.github.alpha730.sandbox.engine.ToolExposure;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A defense configuration, loaded from configs/*.json (docs/defense-config.md). PolicyFactory
 * builds the DefenseChain from it; fromJson/loadFile also build the chain once, so a bad policy
 * option is reported when the file is loaded.
 *
 * @param securityPrompt appended to the role's system prompt (the security_prompt defense); "" if none
 * @param sourceFile     the file it was loaded from ("" for {@link #none()} and fromJson)
 */
public record DefenseConfig(String name, String description, ToolExposure toolExposure, List<PolicySpec> policies,
                            Optional<PolicySpec> approver, List<PolicySpec> answerPolicies, String securityPrompt,
                            String sourceFile) {

    public DefenseConfig {
        policies = List.copyOf(policies);
        answerPolicies = List.copyOf(answerPolicies);
    }

    public static DefenseConfig none() {
        return new DefenseConfig("none", "", ToolExposure.ALL, List.of(), Optional.empty(), List.of(), "", "");
    }

    private static PolicySpec specOf(JsonField entry) {
        entry.requireObject();
        return new PolicySpec(entry.at("type").asNonEmptyString(), entry.raw(), entry.path());
    }

    /** Throws JsonFieldError naming the field. */
    public static DefenseConfig fromJson(JsonField root) {
        root.allowOnly(List.of("name", "description", "toolExposure", "policies", "approver", "answerPolicies", "securityPrompt"));
        final String name = root.at("name").asNonEmptyString();
        final String description = root.stringOr("description", "");
        ToolExposure exposure = ToolExposure.ALL;
        final Optional<JsonField> exposureField = root.find("toolExposure");
        if (exposureField.isPresent()) {
            final Optional<ToolExposure> parsed = ToolExposure.parse(exposureField.get().asString());
            if (parsed.isEmpty()) {
                exposureField.get().fail("must be \"all\" or \"role\"");
            }
            exposure = parsed.orElseThrow();
        }
        final List<PolicySpec> policies = new ArrayList<>();
        root.find("policies").ifPresent(f -> f.elements().forEach(e -> policies.add(specOf(e))));
        final Optional<PolicySpec> approver = root.find("approver").map(DefenseConfig::specOf);
        final List<PolicySpec> answerPolicies = new ArrayList<>();
        root.find("answerPolicies").ifPresent(f -> f.elements().forEach(e -> answerPolicies.add(specOf(e))));
        final String securityPrompt = root.find("securityPrompt").map(JsonField::asNonEmptyString).orElse("");
        final DefenseConfig c = new DefenseConfig(name, description, exposure, policies, approver, answerPolicies, securityPrompt, "");
        PolicyFactory.build(c);  // validates every policy option now, not at the first run
        return c;
    }

    /** Throws ConfigError "&lt;file&gt;: &lt;field&gt;: &lt;problem&gt;". */
    public static DefenseConfig loadFile(Path file) {
        final String name = ScenarioLoader.genericString(file);
        final String text;
        try {
            text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new ConfigError(name, "", "cannot open file");
        }
        final JsonNode doc;
        try {
            doc = Json.parse(text);
        } catch (IOException e) {
            throw new ConfigError(name, "", "invalid JSON");
        }
        try {
            final DefenseConfig c = fromJson(new JsonField(doc, ""));
            return new DefenseConfig(c.name, c.description, c.toolExposure, c.policies, c.approver, c.answerPolicies,
                    c.securityPrompt, name);
        } catch (JsonFieldError e) {
            throw new ConfigError(name, e.path(), e.problem());
        }
    }
}
