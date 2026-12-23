package io.github.alpha730.sandbox.core;

import java.math.BigInteger;

/**
 * nlohmann::json's double-to-text conversion ({@code detail::dtoa_impl}: Grisu2 by Florian Loitsch,
 * then {@code format_buffer}), ported exactly. nlohmann does not always produce the shortest digits
 * (it writes {@code 0.19483324899999999} where the shortest form is {@code 0.194833249}), and the logs
 * must match C++ byte for byte, so this replaces any shortest-digits algorithm. Unsigned 64-bit
 * arithmetic on {@code long}; the cached powers of ten are computed exactly at class load.
 */
final class Grisu2 {

    private static final int ALPHA = -60;
    private static final int MIN_DEC_EXP = -300;
    private static final int DEC_STEP = 8;
    private static final long[] POW_F = new long[79];
    private static final int[] POW_E = new int[79];
    private static final int[] POW_K = new int[79];

    static {
        final BigInteger two63 = BigInteger.ONE.shiftLeft(63);
        final BigInteger two64 = BigInteger.ONE.shiftLeft(64);
        for (int i = 0; i < 79; i++) {
            final int k = MIN_DEC_EXP + DEC_STEP * i;
            final BigInteger num = k >= 0 ? BigInteger.TEN.pow(k) : BigInteger.ONE;
            final BigInteger den = k >= 0 ? BigInteger.ONE : BigInteger.TEN.pow(-k);
            int e = num.bitLength() - den.bitLength() - 64;
            while (true) {
                final BigInteger q = e < 0 ? num.shiftLeft(-e).divide(den) : num.divide(den.shiftLeft(e));
                if (q.compareTo(two64) >= 0) {
                    e++;
                } else if (q.compareTo(two63) < 0) {
                    e--;
                } else {
                    break;
                }
            }
            final BigInteger n = e < 0 ? num.shiftLeft(-e) : num;
            final BigInteger d = e < 0 ? den : den.shiftLeft(e);
            final BigInteger[] qr = n.divideAndRemainder(d);
            BigInteger f = qr[0];
            if (qr[1].shiftLeft(1).compareTo(d) >= 0) {
                f = f.add(BigInteger.ONE);
            }
            if (f.equals(two64)) {
                f = f.shiftRight(1);
                e++;
            }
            POW_F[i] = f.longValue();
            POW_E[i] = e;
            POW_K[i] = k;
        }
    }

    private Grisu2() {
    }

    /** nlohmann {@code to_chars} for a finite double (min exponent -4, max 15). */
    static String toChars(double value) {
        final StringBuilder out = new StringBuilder();
        double v = value;
        if (Double.doubleToRawLongBits(v) < 0) {
            out.append('-');
            v = -v;
        }
        if (v == 0) {
            return out.append("0.0").toString();
        }
        final StringBuilder digits = new StringBuilder();
        final int exp10 = digits(v, digits);
        final int k = digits.length();
        final int n = k + exp10;
        if (k <= n && n <= 15) {
            out.append(digits).append("0".repeat(n - k)).append(".0");
        } else if (0 < n && n <= 15) {
            out.append(digits, 0, n).append('.').append(digits, n, k);
        } else if (-4 < n && n <= 0) {
            out.append("0.").append("0".repeat(-n)).append(digits);
        } else {
            out.append(digits.charAt(0));
            if (k > 1) {
                out.append('.').append(digits, 1, k);
            }
            final int e = n - 1;
            out.append('e').append(e < 0 ? '-' : '+');
            final int abs = Math.abs(e);
            out.append(abs < 10 ? "0" + abs : Integer.toString(abs));
        }
        return out.toString();
    }

    /** diyfp multiplication: the upper 64 bits of the 128-bit product, rounded (ties up). */
    private static long mulF(long x, long y) {
        final long uLo = x & 0xFFFFFFFFL;
        final long uHi = x >>> 32;
        final long vLo = y & 0xFFFFFFFFL;
        final long vHi = y >>> 32;
        final long p0 = uLo * vLo;
        final long p1 = uLo * vHi;
        final long p2 = uHi * vLo;
        final long p3 = uHi * vHi;
        long q = (p0 >>> 32) + (p1 & 0xFFFFFFFFL) + (p2 & 0xFFFFFFFFL);
        q += 1L << 31;
        return p3 + (p2 >>> 32) + (p1 >>> 32) + (q >>> 32);
    }

    /** Writes the digits; returns the decimal exponent. */
    private static int digits(double value, StringBuilder buf) {
        final long bits = Double.doubleToRawLongBits(value);
        final int bigE = (int) (bits >>> 52);
        final long bigF = bits & ((1L << 52) - 1);
        final long vf = bigE == 0 ? bigF : bigF + (1L << 52);
        final int ve = bigE == 0 ? 1 - 1075 : bigE - 1075;
        final boolean lowerCloser = bigF == 0 && bigE > 1;
        long pf = 2 * vf + 1;
        int pe = ve - 1;
        final long mf = lowerCloser ? 4 * vf - 1 : 2 * vf - 1;
        final int me = lowerCloser ? ve - 2 : ve - 1;
        while ((pf >>> 63) == 0) {
            pf <<= 1;
            pe--;
        }
        final long wmf = mf << (me - pe);
        long wf = vf;
        int we = ve;
        while ((wf >>> 63) == 0) {
            wf <<= 1;
            we--;
        }
        final int f = ALPHA - pe - 1;
        final int k = (f * 78913) / (1 << 18) + (f > 0 ? 1 : 0);
        final int index = (-MIN_DEC_EXP + k + (DEC_STEP - 1)) / DEC_STEP;
        final long cf = POW_F[index];
        final int ce = POW_E[index];
        final long w = mulF(wf, cf);
        final long mMinus = mulF(wmf, cf) + 1;
        final long mPlus = mulF(pf, cf) - 1;
        final int e = pe + ce + 64;  // the common binary exponent of w, mMinus and mPlus (all had exponent pe or we = pe)
        int decimalExponent = -POW_K[index];
        long delta = mPlus - mMinus;
        long dist = mPlus - w;
        final int shift = -e;
        final long one = 1L << shift;
        long p1 = mPlus >>> shift;
        long p2 = mPlus & (one - 1);
        int n = 10;
        long pow10 = 1000000000L;
        while (n > 1 && p1 < pow10) {
            n--;
            pow10 /= 10;
        }
        while (n > 0) {
            final long d = p1 / pow10;
            p1 = p1 % pow10;
            buf.append((char) ('0' + d));
            n--;
            final long rest = (p1 << shift) + p2;
            if (Long.compareUnsigned(rest, delta) <= 0) {
                decimalExponent += n;
                round(buf, dist, delta, rest, pow10 << shift);
                return decimalExponent;
            }
            pow10 /= 10;
        }
        int m = 0;
        while (true) {
            p2 *= 10;
            buf.append((char) ('0' + (p2 >>> shift)));
            p2 &= one - 1;
            m++;
            delta *= 10;
            dist *= 10;
            if (Long.compareUnsigned(p2, delta) <= 0) {
                break;
            }
        }
        decimalExponent -= m;
        round(buf, dist, delta, p2, one);
        return decimalExponent;
    }

    private static void round(StringBuilder buf, long dist, long delta, long rest, long tenK) {
        while (Long.compareUnsigned(rest, dist) < 0 && Long.compareUnsigned(delta - rest, tenK) >= 0
                && (Long.compareUnsigned(rest + tenK, dist) < 0 || Long.compareUnsigned(dist - rest, rest + tenK - dist) > 0)) {
            final int last = buf.length() - 1;
            buf.setCharAt(last, (char) (buf.charAt(last) - 1));
            rest += tenK;
        }
    }
}
