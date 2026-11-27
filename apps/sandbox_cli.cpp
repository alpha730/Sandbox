// sandbox_cli: command-line entry point.
// Stage 1 skeleton only. The real commands (run, list-scenarios) arrive in stage 5.

#include <iostream>
#include <string>

int main(int argc, char* argv[]) {
    if (argc > 1 && std::string(argv[1]) == "--version") {
        std::cout << "sandbox_cli 0.1.0 (stage 1 skeleton)\n";
        return 0;
    }
    std::cout << "sandbox_cli: no commands implemented yet (stage 1 skeleton).\n"
                 "Usage: sandbox_cli --version\n";
    return 0;
}
