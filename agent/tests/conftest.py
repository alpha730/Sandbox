"""The Java Tool Gateway for the integration tests: started once per session from the built backend
(`cd backend && gradlew installDist`), on 127.0.0.1 with a free port, a fresh token in a temporary
file and an empty usage folder (so no real log can cause a budget or quiet-window refusal)."""
import os
import shutil
import subprocess
import sys
import threading
from pathlib import Path

import pytest

sys.path.insert(0, str(Path(__file__).resolve().parent))

from support import ROOT  # noqa: E402

LIB = ROOT / "backend" / "build" / "install" / "sandbox-backend" / "lib"


def _java() -> str:
    home = os.environ.get("JAVA_HOME")
    if home and (Path(home) / "bin").is_dir():
        for name in ("java.exe", "java"):
            if (Path(home) / "bin" / name).exists():
                return str(Path(home) / "bin" / name)
    found = shutil.which("java")
    if not found:
        pytest.fail("no java found (set JAVA_HOME)")
    return found


class RunningGateway:
    def __init__(self, process, url, token, log_root):
        self.process = process
        self.url = url
        self.token = token
        self.log_root = log_root

    def client(self):
        from sandbox_agent.gateway_client import GatewayClient
        return GatewayClient(self.url, self.token)


def start_gateway(tmp: Path, agent_timeout_s: int = 120) -> RunningGateway:
    if not LIB.is_dir():
        pytest.fail(f"build the Java backend first: cd backend && gradlew installDist (missing {LIB})")
    token_file = tmp / "token"
    usage = tmp / "usage"
    usage.mkdir(parents=True, exist_ok=True)
    cmd = [_java(), "-cp", str(LIB / "*"), "io.github.alpha730.sandbox.app.GatewayMain", "--port", "0", "--root", str(ROOT),
           "--usage-dir", str(usage), "--no-extra-usage-dir", "--token-file", str(token_file), "--agent-timeout-s", str(agent_timeout_s)]
    process = subprocess.Popen(cmd, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, encoding="utf-8")
    first = process.stdout.readline()
    if "Tool Gateway on http://127.0.0.1:" not in first:
        process.kill()
        pytest.fail("the gateway did not start: " + first + process.stdout.read())
    url = first.split(" ")[3]
    threading.Thread(target=lambda: process.stdout.read(), daemon=True).start()  # keep the pipe drained
    return RunningGateway(process, url, token_file.read_text(), ROOT)


@pytest.fixture(scope="session")
def gateway(tmp_path_factory):
    g = start_gateway(tmp_path_factory.mktemp("gateway"))
    yield g
    g.process.terminate()
    g.process.wait(timeout=30)


def fresh_log_dir(name: str) -> str:
    """A fresh folder under backend/build/ (inside the project root, as log_dir must be), relative to the root."""
    d = ROOT / "backend" / "build" / "agent-logs" / name
    shutil.rmtree(d, ignore_errors=True)
    d.mkdir(parents=True)
    return d.relative_to(ROOT).as_posix()
