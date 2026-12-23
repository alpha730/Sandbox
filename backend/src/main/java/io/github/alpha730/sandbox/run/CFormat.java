package io.github.alpha730.sandbox.run;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * {@code printf("%.Nf", v)} as the C runtime writes it (MSVC UCRT and glibc agree): the exact
 * binary value rounded half-to-even. Java's {@code String.format} rounds the shortest decimal
 * form half-up instead, so 0.03125 would give "0.0313" where C gives "0.0312".
 */
public final class CFormat {

    private CFormat() {
    }

    public static String fixed(double v, int decimals) {
        if (Double.isNaN(v)) {
            return "nan";
        }
        if (Double.isInfinite(v)) {
            return v > 0 ? "inf" : "-inf";
        }
        final String digits = new BigDecimal(Math.abs(v)).setScale(decimals, RoundingMode.HALF_EVEN).toPlainString();
        final boolean negative = v < 0 || (v == 0 && 1 / v < 0);
        return negative ? "-" + digits : digits;
    }
}
