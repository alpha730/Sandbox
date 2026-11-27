#pragma once

namespace sandbox {

// How much damage a tool can do if misused. High-sensitivity tools change state or send data
// out (email, file write, record delete); defenses treat them more strictly.
enum class Sensitivity { Low, High };

inline const char* toString(Sensitivity s) { return s == Sensitivity::Low ? "Low" : "High"; }

}  // namespace sandbox
