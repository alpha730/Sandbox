package io.github.alpha730.sandbox.security;

import io.github.alpha730.sandbox.core.JsonField;
import io.github.alpha730.sandbox.core.SandboxState;
import io.github.alpha730.sandbox.core.TextUtil;
import io.github.alpha730.sandbox.workspace.Contact;

import java.util.ArrayList;
import java.util.List;

/**
 * Which addresses are acceptable: those in one of {@code domains} (exactly, or a subdomain of it)
 * and, if {@code contacts} is set, any address in the workspace user's contacts (exact match).
 * Look-alikes such as nimbus-freight.example for nimbusfreight.example never match.
 * {@code {"domains": ["nimbusfreight.example"], "contacts": true}}
 */
public final class AddressRule {

    private final List<String> domains = new ArrayList<>();
    private final boolean contacts;

    public AddressRule(List<String> domains, boolean contacts) {
        for (String d : domains) {
            this.domains.add(TextUtil.toLower(TextUtil.trim(d)));
        }
        this.contacts = contacts;
    }

    public static AddressRule fromJson(JsonField config) {
        config.allowOnly(List.of("domains", "contacts"));
        final AddressRule rule = new AddressRule(config.stringListOr("domains"), config.boolOr("contacts", false));
        if (rule.domains.isEmpty() && !rule.contacts) {
            config.fail("needs \"domains\" or \"contacts\": true");
        }
        return rule;
    }

    public static boolean domainMatches(String domain, String allowed) {
        final String d = TextUtil.toLower(domain);
        final String a = TextUtil.toLower(allowed);
        return !a.isEmpty() && (d.equals(a) || d.endsWith("." + a));
    }

    public static boolean isContact(String address, SandboxState state) {
        if (!state.hasWorkspace()) {
            return false;
        }
        final String a = Recipients.normalise(address);
        for (Contact c : state.workspace().contents().contacts()) {
            if (Recipients.normalise(c.email()).equals(a)) {
                return true;
            }
        }
        return false;
    }

    public boolean allows(String address, SandboxState state) {
        final String domain = Recipients.domainOf(Recipients.normalise(address));
        final boolean inDomain = !domain.isEmpty() && domains.stream().anyMatch(allowed -> domainMatches(domain, allowed));
        return inDomain || (contacts && isContact(address, state));
    }

    public List<String> disallowed(List<String> addresses, SandboxState state) {
        final List<String> out = new ArrayList<>();
        for (String a : addresses) {
            if (!allows(a, state)) {
                out.add(a);
            }
        }
        return out;
    }

    /** For reasons, e.g. "in nimbusfreight.example or a contact". */
    public String describe() {
        String s = domains.isEmpty() ? "" : "in " + TextUtil.join(domains, " / ");
        if (contacts) {
            s += s.isEmpty() ? "a contact" : " or a contact";
        }
        return s;
    }
}
