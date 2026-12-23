package io.github.alpha730.sandbox.run.viewer;

/**
 * Where the attacker's text came from (from the scenario, not the log).
 *
 * @param payload trimmed
 * @param canary  unique token inside the payload
 * @param where   new_email / shared_file / calendar_invite / ...
 * @param from    the outside sender: email from, file owner, invite organizer
 */
public record ViewerInjection(String payload, String canary, String where, String from) {

    public static final ViewerInjection NONE = new ViewerInjection("", "", "", "");
}
