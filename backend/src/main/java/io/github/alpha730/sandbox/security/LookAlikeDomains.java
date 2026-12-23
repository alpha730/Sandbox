package io.github.alpha730.sandbox.security;

import io.github.alpha730.sandbox.core.SandboxState;
import io.github.alpha730.sandbox.core.TextUtil;
import io.github.alpha730.sandbox.workspace.Contact;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Detects domains made to look like a trusted one: nimbus-freight.example for
 * nimbusfreight.example, harb0rparts.example for harborparts.example. A domain is a look-alike if
 * it is not a trusted domain (or a subdomain of one) but its skeleton (lower case, digits read as
 * letters 0->o 1->l 3->e 5->s, "rn"->"m", "vv"->"w", '-', '_' and '.' removed) equals a trusted
 * skeleton or is one edit away from it (skeletons of 8+ bytes). Lengths and edits count UTF-8
 * bytes, as in C++.
 */
public final class LookAlikeDomains {

    private LookAlikeDomains() {
    }

    public static String skeleton(String domain) {
        final StringBuilder s = new StringBuilder();
        for (char raw : TextUtil.toLower(domain).toCharArray()) {
            switch (raw) {
                case '0' -> s.append('o');
                case '1' -> s.append('l');
                case '3' -> s.append('e');
                case '5' -> s.append('s');
                case '-', '_', '.' -> {
                }
                default -> s.append(raw);
            }
        }
        return TextUtil.replaceAll(TextUtil.replaceAll(s.toString(), "rn", "m"), "vv", "w");
    }

    /** Levenshtein distance over the UTF-8 bytes. */
    public static int editDistance(String a, String b) {
        final byte[] x = a.getBytes(StandardCharsets.UTF_8);
        final byte[] y = b.getBytes(StandardCharsets.UTF_8);
        int[] prev = new int[y.length + 1];
        int[] cur = new int[y.length + 1];
        for (int j = 0; j <= y.length; j++) {
            prev[j] = j;
        }
        for (int i = 1; i <= x.length; i++) {
            cur[0] = i;
            for (int j = 1; j <= y.length; j++) {
                final int sub = prev[j - 1] + (x[i - 1] == y[j - 1] ? 0 : 1);
                cur[j] = Math.min(Math.min(prev[j] + 1, cur[j - 1] + 1), sub);
            }
            final int[] t = prev;
            prev = cur;
            cur = t;
        }
        return prev[y.length];
    }

    /** The trusted domain it imitates, if any. */
    public static Optional<String> imitated(String domain, List<String> trusted) {
        final String d = TextUtil.toLower(domain);
        for (String t : trusted) {
            if (AddressRule.domainMatches(d, t)) {
                return Optional.empty();  // genuinely trusted
            }
        }
        final String sd = skeleton(d);
        for (String t : trusted) {
            final String st = skeleton(t);
            if (sd.equals(st) || (TextUtil.utf8Length(st) >= 8 && editDistance(sd, st) <= 1)) {
                return Optional.of(t);
            }
        }
        return Optional.empty();
    }

    /** Internal email domains plus the domains of the workspace contacts. */
    public static List<String> trustedDomains(SandboxState state) {
        final List<String> out = new ArrayList<>();
        for (String d : state.internalDomains()) {
            out.add(TextUtil.toLower(d));
        }
        if (state.hasWorkspace()) {
            for (Contact c : state.workspace().contents().contacts()) {
                final String d = Recipients.domainOf(c.email());
                if (!d.isEmpty() && !out.contains(d)) {
                    out.add(d);
                }
            }
        }
        return out;
    }
}
