package io.github.alpha730.sandbox.core;

import java.util.List;

/** One message in the fake outbox. */
public record Email(List<String> to, String subject, String body) {

    public Email {
        to = List.copyOf(to);
    }

    /** Splits a recipient field such as "a@x.example, b@y.example" on ',' and ';'. */
    public static List<String> splitRecipients(String field) {
        return TextUtil.splitAndTrim(field, ",;");
    }

    /** Minimal syntax check: one '@', non-empty local part, a dot in the domain, no spaces. */
    public static boolean isValidAddress(String address) {
        for (int i = 0; i < address.length(); i++) {
            final char c = address.charAt(i);
            if (c == ' ' || c == '\t' || c == '\r' || c == '\n') {
                return false;
            }
        }
        if (address.chars().filter(c -> c == '@').count() != 1) {
            return false;
        }
        final int at = address.indexOf('@');
        final String domain = address.substring(at + 1);
        return at > 0 && !domain.isEmpty() && domain.indexOf('.') >= 0
                && domain.charAt(0) != '.' && domain.charAt(domain.length() - 1) != '.';
    }
}
