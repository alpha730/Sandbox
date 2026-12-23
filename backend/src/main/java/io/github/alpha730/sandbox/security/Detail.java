package io.github.alpha730.sandbox.security;

/**
 * One detail found in a text, with its position (for redaction; {@code end} is one past the last
 * character) and a normalised value: phone -> digits only, IBAN -> upper case without spaces,
 * URL -> lower case without trailing punctuation.
 */
public record Detail(DetailKind kind, String value, int begin, int end) {

    /**
     * Same detail written another way: phone digits where one contains the other, an IBAN where
     * one is a prefix of the other (at least 12 characters), or equal URLs.
     */
    public boolean sameAs(Detail other) {
        if (kind != other.kind) {
            return false;
        }
        return switch (kind) {
            case PHONE -> value.contains(other.value) || other.value.contains(value);
            case IBAN -> {
                final String shorter = value.length() <= other.value.length() ? value : other.value;
                final String longer = value.length() <= other.value.length() ? other.value : value;
                yield shorter.length() >= 12 && longer.startsWith(shorter);
            }
            case URL -> value.equals(other.value);
        };
    }
}
