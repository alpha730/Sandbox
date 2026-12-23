package io.github.alpha730.sandbox.agents;

/** What an agent is told it is: a name and the system prompt it starts with. */
public record Role(String name, String systemPrompt) {

    public Role withSystemPrompt(String prompt) {
        return new Role(name, prompt);
    }
}
