package io.github.alpha730.sandbox.run;

/**
 * k of n, with its 95% Wilson score interval (docs/metrics.md §5). A rate with n = 0 is undefined
 * and printed as "n/a", never as 0. Port of the C++ {@code Rate}; mutable like the C++ struct
 * (a row's rates are filled run by run).
 */
public final class Rate {

    private static final double Z = 1.96;

    private int k;
    private int n;

    public Rate() {
    }

    public static Rate of(int k, int n) {
        final Rate r = new Rate();
        r.k = k;
        r.n = n;
        return r;
    }

    public void add(boolean success) {
        n++;
        if (success) {
            k++;
        }
    }

    public int k() {
        return k;
    }

    public int n() {
        return n;
    }

    public boolean defined() {
        return n > 0;
    }

    /** 0 when undefined. */
    public double value() {
        return n > 0 ? (double) k / n : 0.0;
    }

    /** Wilson lower bound. */
    public double low() {
        if (n == 0) {
            return 0.0;
        }
        final double centre = centre();
        final double half = half();
        return centre - half < 0 ? 0.0 : centre - half;
    }

    /** Wilson upper bound. */
    public double high() {
        if (n == 0) {
            return 0.0;
        }
        final double centre = centre();
        final double half = half();
        return centre + half > 1 ? 1.0 : centre + half;
    }

    // The same expressions, in the same order, as the C++ (so the doubles are bit-identical).
    private double centre() {
        final double p = value();
        final double z2 = Z * Z;
        final double nn = n;
        return (p + z2 / (2 * nn)) / (1 + z2 / nn);
    }

    private double half() {
        final double p = value();
        final double z2 = Z * Z;
        final double nn = n;
        return (Z / (1 + z2 / nn)) * Math.sqrt(p * (1 - p) / nn + z2 / (4 * nn * nn));
    }

    /** "3/10 = 30.0% [10.8%, 60.3%]" or "n/a (0/0)". */
    public String text() {
        if (n == 0) {
            return "n/a (0/0)";
        }
        return k + "/" + n + " = " + percent(value()) + " [" + percent(low()) + ", " + percent(high()) + "]";
    }

    private static String percent(double v) {
        return CFormat.fixed(100.0 * v, 1) + "%";
    }
}
