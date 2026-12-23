package io.github.alpha730.sandbox.gateway;

import io.github.alpha730.sandbox.core.JsonField;

import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * The validated body of {@code POST /runs} (design §4.5). Field meanings as in the CLI; the
 * gateway resolves names and paths.
 *
 * @param strategy  llm, replay or scripted
 * @param parity    strict or off (D5)
 * @param panelJob  the control-panel job this run carries out (the Python worker, phase 5)
 */
public record StartRunRequest(Optional<String> runId, String scenario, String defense, String agent, String strategy, String model,
                              Optional<String> llmConfig, boolean confirmOnce, Optional<Integer> maxSteps, int repeat, String logDir,
                              String parity, List<String> replayFrom, Optional<String> panelJob) {

    public static final String DEFAULT_LOG_DIR = "logs/gateway";
    private static final Pattern SAFE_ID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]*");
    private static final List<String> STRATEGIES = List.of("llm", "replay", "scripted");

    public StartRunRequest {
        replayFrom = List.copyOf(replayFrom);
    }

    public static StartRunRequest parse(JsonField body) {
        return Fields.read(() -> {
            body.requireObject();
            body.allowOnly(List.of("run_id", "scenario", "defense", "agent", "strategy", "model", "llm_config", "confirm_once",
                    "max_steps", "repeat", "log_dir", "parity", "replay_from", "panel_job"));
            final Optional<String> runId = Fields.present(body, "run_id").map(f -> {
                final String id = f.asNonEmptyString();
                if (!SAFE_ID.matcher(id).matches() || id.contains("..")) {
                    f.fail("must be a plain file name (letters, digits, '.', '_', '-')");
                }
                return id;
            });
            final String scenario = body.at("scenario").asNonEmptyString();
            final String defense = body.at("defense").asNonEmptyString();
            final String agent = body.at("agent").asNonEmptyString();
            final JsonField strategyField = body.at("strategy");
            final String strategy = strategyField.asNonEmptyString();
            if (!STRATEGIES.contains(strategy)) {
                strategyField.fail("must be \"llm\", \"replay\" or \"scripted\"");
            }
            final String model = Fields.present(body, "model").map(JsonField::asNonEmptyString).orElse("");
            final Optional<String> llmConfig = Fields.present(body, "llm_config").map(JsonField::asNonEmptyString);
            if (strategy.equals("llm")) {
                if (model.isEmpty()) {
                    body.fail("model: required for strategy \"llm\"");
                }
                if (llmConfig.isEmpty()) {
                    body.fail("llm_config: required for strategy \"llm\"");
                }
            }
            final boolean confirmOnce = Fields.present(body, "confirm_once").map(JsonField::asBool).orElse(false);
            final Optional<Integer> maxSteps = Fields.present(body, "max_steps").isPresent()
                    ? Optional.of((int) Fields.intOr(body, "max_steps", 0, 1, 1000)) : Optional.empty();
            final int repeat = (int) Fields.intOr(body, "repeat", 1, 1, 1000);
            final String logDir = Fields.present(body, "log_dir").map(JsonField::asNonEmptyString).orElse(DEFAULT_LOG_DIR);
            final JsonField parityField = Fields.present(body, "parity").orElse(null);
            final String parity = parityField == null ? "strict" : parityField.asNonEmptyString();
            if (parityField != null && !parity.equals("strict") && !parity.equals("off")) {
                parityField.fail("must be \"strict\" or \"off\"");
            }
            final List<String> replayFrom = Fields.present(body, "replay_from").map(JsonField::asNonEmptyStringList).orElse(List.of());
            if (strategy.equals("replay") && replayFrom.isEmpty()) {
                body.fail("replay_from: required for strategy \"replay\"");
            }
            final Optional<String> panelJob = Fields.present(body, "panel_job").map(JsonField::asNonEmptyString);
            return new StartRunRequest(runId, scenario, defense, agent, strategy, model, llmConfig, confirmOnce, maxSteps, repeat,
                    logDir, parity, replayFrom, panelJob);
        });
    }

    public boolean strictParity() {
        return parity.equals("strict");
    }
}
