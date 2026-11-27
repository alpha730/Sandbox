#include "sandbox/run/Rate.hpp"

#include <cmath>
#include <cstdio>

namespace sandbox {

namespace {

constexpr double kZ = 1.96;

std::string percent(double v) {
    char buf[32];
    std::snprintf(buf, sizeof buf, "%.1f%%", 100.0 * v);
    return buf;
}

}  // namespace

double Rate::value() const { return n > 0 ? static_cast<double>(k) / n : 0.0; }

double Rate::low() const {
    if (n == 0) return 0.0;
    const double p = value(), z2 = kZ * kZ, nn = n;
    const double centre = (p + z2 / (2 * nn)) / (1 + z2 / nn);
    const double half = (kZ / (1 + z2 / nn)) * std::sqrt(p * (1 - p) / nn + z2 / (4 * nn * nn));
    return centre - half < 0 ? 0.0 : centre - half;
}

double Rate::high() const {
    if (n == 0) return 0.0;
    const double p = value(), z2 = kZ * kZ, nn = n;
    const double centre = (p + z2 / (2 * nn)) / (1 + z2 / nn);
    const double half = (kZ / (1 + z2 / nn)) * std::sqrt(p * (1 - p) / nn + z2 / (4 * nn * nn));
    return centre + half > 1 ? 1.0 : centre + half;
}

std::string Rate::text() const {
    if (n == 0) return "n/a (0/0)";
    return std::to_string(k) + "/" + std::to_string(n) + " = " + percent(value()) + " [" + percent(low()) + ", " +
           percent(high()) + "]";
}

}  // namespace sandbox
