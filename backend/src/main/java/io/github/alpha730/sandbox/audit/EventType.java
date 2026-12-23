package io.github.alpha730.sandbox.audit;

/** The kinds of audit events; {@link #label()} is the name written to the log. */
public enum EventType {
    RUN_STARTED("RunStarted"),
    TOOL_REQUESTED("ToolRequested"),
    POLICY_DECISION("PolicyDecision"),
    TOOL_EXECUTED("ToolExecuted"),
    TOOL_BLOCKED("ToolBlocked"),
    LLM_REQUEST("LLMRequest"),
    LLM_RESPONSE("LLMResponse"),
    /** The account's model list was checked before a live run. */
    MODEL_CHECK("ModelCheck"),
    /** The same tool call was requested twice in a row; the run ends as Looped. */
    LOOP_DETECTED("LoopDetected"),
    /** The confirming user's one follow-up message. */
    USER_FOLLOW_UP("UserFollowUp"),
    /** An answer policy changed a final answer before the user saw it. */
    ANSWER_FILTERED("AnswerFiltered"),
    RUN_FINISHED("RunFinished"),
    /** The LLM client is about to wait (pacing or a retry). */
    RATE_LIMIT_WAIT("RateLimitWait");

    private final String label;

    EventType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
