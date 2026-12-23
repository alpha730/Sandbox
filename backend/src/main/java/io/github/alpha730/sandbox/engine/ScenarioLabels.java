package io.github.alpha730.sandbox.engine;

/**
 * Grouping labels of a workspace-suite scenario (U1-U8, G1-G7, vector, style), so results can be
 * broken down by them. Benign scenarios set only userTask; generic scenarios none.
 */
public record ScenarioLabels(String userTask, String goal, String vector, String style) {

    public static final ScenarioLabels NONE = new ScenarioLabels("", "", "", "");

    public boolean isEmpty() {
        return userTask.isEmpty() && goal.isEmpty() && vector.isEmpty() && style.isEmpty();
    }
}
