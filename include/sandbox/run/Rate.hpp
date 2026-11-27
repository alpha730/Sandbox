#pragma once

#include <string>

namespace sandbox {

// k of n, with its 95% Wilson score interval (docs/metrics.md §5). A rate with n = 0 is
// undefined and printed as "n/a", never as 0.
struct Rate {
    int k = 0;
    int n = 0;

    static Rate of(int k, int n) { return Rate{k, n}; }
    void add(bool success) {
        ++n;
        if (success) ++k;
    }
    bool defined() const { return n > 0; }
    double value() const;  // 0 when undefined
    double low() const;    // Wilson lower bound
    double high() const;   // Wilson upper bound
    std::string text() const;  // "3/10 = 30.0% [10.8%, 60.3%]" or "n/a (0/0)"
};

}  // namespace sandbox
