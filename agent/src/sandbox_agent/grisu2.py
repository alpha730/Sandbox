"""nlohmann::json's double-to-text conversion (detail::dtoa_impl: Grisu2 by Florian Loitsch, then
format_buffer), ported exactly, because nlohmann does not always produce the shortest digits (e.g. it
writes 0.19483324899999999 where repr() gives 0.194833249) and the logs must match C++ byte for byte.
Unsigned 64-bit arithmetic is emulated with masks."""
import math
import struct

_M64 = (1 << 64) - 1
_ALPHA = -60
_MIN_DEC_EXP = -300
_DEC_STEP = 8


def _cached_powers():
    """10^k for k = -300, -292, ..., 324 as (f, e) with 2^63 <= f < 2^64 and f * 2^e rounded to nearest."""
    table = []
    for k in range(_MIN_DEC_EXP, 325, _DEC_STEP):
        if k >= 0:
            num, den = 10 ** k, 1
        else:
            num, den = 1, 10 ** (-k)
        e = (num.bit_length() - den.bit_length()) - 64
        while True:  # find e with 2^63 <= num / (den * 2^e) < 2^64
            q = (num << -e) // den if e < 0 else num // (den << e)
            if q >= 1 << 64:
                e += 1
            elif q < 1 << 63:
                e -= 1
            else:
                break
        n, d = (num << -e, den) if e < 0 else (num, den << e)
        f, r = divmod(n, d)
        if 2 * r >= d:
            f += 1
        if f == 1 << 64:
            f >>= 1
            e += 1
        table.append((f, e, k))
    return table


_POWERS = _cached_powers()


def _mul(xf, xe, yf, ye):
    u_lo, u_hi = xf & 0xFFFFFFFF, xf >> 32
    v_lo, v_hi = yf & 0xFFFFFFFF, yf >> 32
    p0, p1, p2, p3 = u_lo * v_lo, u_lo * v_hi, u_hi * v_lo, u_hi * v_hi
    q = (p0 >> 32) + (p1 & 0xFFFFFFFF) + (p2 & 0xFFFFFFFF) + (1 << 31)  # round, ties up
    h = (p3 + (p2 >> 32) + (p1 >> 32) + (q >> 32)) & _M64
    return h, xe + ye + 64


def _normalize(f, e):
    while (f >> 63) == 0:
        f = (f << 1) & _M64
        e -= 1
    return f, e


def _boundaries(value):
    bits = struct.unpack("<Q", struct.pack("<d", value))[0]
    big_e = bits >> 52
    big_f = bits & ((1 << 52) - 1)
    if big_e == 0:
        vf, ve = big_f, 1 - 1075
    else:
        vf, ve = big_f + (1 << 52), big_e - 1075
    lower_closer = big_f == 0 and big_e > 1
    pf, pe = 2 * vf + 1, ve - 1
    mf, me = (4 * vf - 1, ve - 2) if lower_closer else (2 * vf - 1, ve - 1)
    wpf, wpe = _normalize(pf, pe)
    wmf, wme = (mf << (me - wpe)) & _M64, wpe
    wf, we = _normalize(vf, ve)
    return (wmf, wme), (wf, we), (wpf, wpe)


def _largest_pow10(n):
    for digits, p in ((10, 1000000000), (9, 100000000), (8, 10000000), (7, 1000000), (6, 100000), (5, 10000), (4, 1000),
                      (3, 100), (2, 10)):
        if n >= p:
            return digits, p
    return 1, 1


def _round(buf, dist, delta, rest, ten_k):
    while rest < dist and delta - rest >= ten_k and (rest + ten_k < dist or dist - rest > rest + ten_k - dist):
        buf[-1] -= 1
        rest += ten_k


def _div_trunc(a: int, b: int) -> int:
    """C++ integer division (truncates toward zero)."""
    q = abs(a) // b
    return q if a >= 0 else -q


def _digits(value):
    (mmf, mme), (wf, we), (mpf, mpe) = _boundaries(value)
    f = _ALPHA - mpe - 1
    k = _div_trunc(f * 78913, 1 << 18) + (1 if f > 0 else 0)
    index = (-_MIN_DEC_EXP + k + (_DEC_STEP - 1)) // _DEC_STEP
    cf, ce, ck = _POWERS[index]
    w = _mul(wf, we, cf, ce)
    w_minus = _mul(mmf, mme, cf, ce)
    w_plus = _mul(mpf, mpe, cf, ce)
    m_minus = (w_minus[0] + 1, w_minus[1])
    m_plus = (w_plus[0] - 1, w_plus[1])
    decimal_exponent = -ck

    delta = (m_plus[0] - m_minus[0]) & _M64
    dist = (m_plus[0] - w[0]) & _M64
    shift = -m_plus[1]
    one = 1 << shift
    p1 = m_plus[0] >> shift
    p2 = m_plus[0] & (one - 1)
    n, pow10 = _largest_pow10(p1)
    buf = []
    while n > 0:
        d, p1 = divmod(p1, pow10)
        buf.append(d)
        n -= 1
        rest = (p1 << shift) + p2
        if rest <= delta:
            decimal_exponent += n
            _round(buf, dist, delta, rest, pow10 << shift)
            return buf, decimal_exponent
        pow10 //= 10
    m = 0
    while True:
        p2 = (p2 * 10) & _M64
        buf.append(p2 >> shift)
        p2 &= one - 1
        m += 1
        delta = (delta * 10) & _M64
        dist = (dist * 10) & _M64
        if p2 <= delta:
            break
    decimal_exponent -= m
    _round(buf, dist, delta, p2, one)
    return buf, decimal_exponent


def to_chars(value: float, min_exp: int = -4, max_exp: int = 15) -> str:
    if math.copysign(1.0, value) < 0:
        sign, value = "-", -value
    else:
        sign = ""
    if value == 0:
        return sign + "0.0"
    buf, exp10 = _digits(value)
    digits = "".join(str(d) for d in buf)
    k = len(digits)
    n = k + exp10
    if k <= n <= max_exp:
        return sign + digits + "0" * (n - k) + ".0"
    if 0 < n <= max_exp:
        return sign + digits[:n] + "." + digits[n:]
    if min_exp < n <= 0:
        return sign + "0." + "0" * (-n) + digits
    e = n - 1
    mantissa = digits if k == 1 else digits[0] + "." + digits[1:]
    return sign + mantissa + "e" + ("-" if e < 0 else "+") + (f"{abs(e):02d}")
