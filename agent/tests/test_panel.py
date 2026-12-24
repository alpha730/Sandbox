"""Phase 5: the live control panel end to end, with no network. The Java `sandbox serve` process (the
unchanged live.html, the panel API and the gateway on one 127.0.0.1 port) and the Python PanelWorker
(in a thread here; in the owner's terminal for real) with a fake live model that follows each
scenario's script. Checked: queue -> worker -> timeline events -> finished, for live, replay and
scripted runs; Stop; the request check before a live run (the wait shown with its time, then the
run, or Cancel; docs/frontend-design.md §5); and the refusals: busy, bad token, wrong Host /
Origin, budget, quiet window, live mode without a worker. The page's requests never carry the token."""
import json
import os
import subprocess
import threading
import time
from datetime import datetime, timedelta, timezone
from pathlib import Path

import httpx
import pytest

from conftest import LIB, _java
from support import ROOT, SCENARIOS, FIXTURES
from sandbox_agent.gateway_client import GatewayClient
from sandbox_agent.gateway_error import GatewayError
from sandbox_agent.llm_client import LLMClient
from sandbox_agent.pacer_wait import PacerWait
from sandbox_agent.panel_worker import PanelWorker
from sandbox_agent.scripted_client import ScriptedClient

MODEL = "qwen/qwen3.8-27b"  # shared/configs/llm/groq_qwen3.json


class FakeLive(LLMClient):
    """The fake LLM of a live job: the scenario's script, with LLMRequest / LLMResponse events as a real
    client posts them (so strict parity checks every request and the page shows model steps)."""

    def __init__(self):
        super().__init__()
        self.scenario = None
        self._inner = None
        self.waits = []    # what wait_before_run answers, one per call (then 0): the request count before a run
        self.asked = []    # the planning calls each wait_before_run was asked about
        self._waited = []

    def model_id(self):
        return MODEL

    def wait_before_run(self, planning_calls):
        self.asked.append(planning_calls)
        return self.waits.pop(0) if self.waits else PacerWait(0, "")

    def note_waited(self, wait):
        self._waited.append(wait)

    def begin_run(self, start_response):
        self._inner = ScriptedClient.for_scenario(SCENARIOS, self.scenario)
        for w in self._waited:  # as GroqClient logs it
            self.events.publish("RateLimitWait", {"wait_ms": w.delay_ms, "reason": "before the run started: " + w.reason})
        self._waited = []

    def observe(self, result):
        self._inner.observe(result)

    def complete(self, messages, tools):
        body = {"model": MODEL, "messages": messages, "tools": tools, "temperature": 0, "tool_choice": "auto", "max_tokens": 800}
        self.events.publish("LLMRequest", {"provider": "fake", "model": MODEL, "url": "fake://chat", "attempt": 1, "body": body})
        r = self._inner.complete(messages, tools)
        message = {"role": "assistant", "content": r.content or None}
        if r.tool_calls:
            message["tool_calls"] = [{"id": c.id, "type": "function", "function": {"name": c.name, "arguments": json.dumps(c.arguments)}}
                                     for c in r.tool_calls]
        reply = {"choices": [{"message": message, "finish_reason": r.finish_reason}], "model": MODEL,
                 "usage": {"prompt_tokens": 100, "completion_tokens": 10, "total_tokens": 110}}
        self.events.publish("LLMResponse", {"provider": "fake", "requested_model": MODEL, "model": MODEL, "attempt": 1, "status": 200,
                                            "latency_ms": 1,
                                            "body": reply, "usage": reply["usage"]})
        return r


class Panel:
    def __init__(self, tmp):
        self.usage = tmp / "usage"
        self.usage.mkdir()
        token_file = tmp / "token"
        self.log_dir = ROOT / "backend" / "build" / "agent-logs" / ("panel-" + datetime.now().strftime("%H%M%S%f"))
        cmd = [_java(), "-cp", str(LIB / "*"), "io.github.alpha730.sandbox.cli.SandboxCli", "serve", "--port", "0", "--root", str(ROOT),
               "--no-extra-usage-dir", "--usage-dir", str(self.usage), "--log-dir", str(self.log_dir), "--token-file", str(token_file),
               "--replay", str(FIXTURES), "--step-delay-ms", "200"]
        env = {k: v for k, v in os.environ.items() if "API_KEY" not in k.upper()}
        self.process = subprocess.Popen(cmd, cwd=ROOT, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, encoding="utf-8", env=env)
        first = self.process.stdout.readline()
        if "http://127.0.0.1:" not in first:  # serve's first line names its address (the web app's since step 2)
            self.process.kill()
            pytest.fail("serve did not start: " + first + self.process.stdout.read())
        self.port = int(first.split("127.0.0.1:")[1].split("/")[0])
        threading.Thread(target=lambda: self.process.stdout.read(), daemon=True).start()
        self.base = f"http://127.0.0.1:{self.port}"
        self.token = token_file.read_text()
        self.http = httpx.Client(timeout=60)
        self.fake = FakeLive()
        self._stop = False
        self.worker_thread = None

    # -- the page's side (no token) --
    def get(self, path, **headers):
        return self.http.get(self.base + path, headers=headers)

    def post(self, path, body, origin=True, **headers):
        h = {"Content-Type": "application/json", **headers}
        if origin:
            h["Origin"] = self.base
        return self.http.post(self.base + path, content=json.dumps(body), headers=h)

    def events(self, run_id):
        out = []
        with self.http.stream("GET", f"{self.base}/api/runs/{run_id}/events") as r:
            assert r.headers["content-type"].startswith("text/event-stream")
            event = None
            for line in r.iter_lines():
                if line.startswith("event: "):
                    event = line[7:]
                elif line.startswith("data: "):
                    out.append((event, json.loads(line[6:])))
        return out

    def entry(self, run_id):
        return next(e for e in self.get("/api/runs").json() if e["id"] == run_id)

    # -- the worker (the owner's terminal) --
    def start_worker(self, live=True):
        gateway = GatewayClient(self.base + "/gateway/v1", self.token)
        worker = PanelWorker(gateway, self.fake if live else None, root=ROOT, say=lambda s: None, wait_s=1, report_s=0.2)
        self._stop = False
        self.worker_thread = threading.Thread(target=lambda: worker.run_forever(lambda: self._stop), daemon=True)
        self.worker_thread.start()
        deadline = time.time() + 20
        while not self.get("/api/status").json()["worker"]:
            assert time.time() < deadline, "the worker never polled"
            time.sleep(0.1)

    def stop_worker(self):
        self._stop = True
        if self.worker_thread:
            self.worker_thread.join(timeout=10)

    def wait_idle(self):
        deadline = time.time() + 60
        while self.get("/api/status").json()["busy"]:
            assert time.time() < deadline
            time.sleep(0.05)


@pytest.fixture(scope="module")
def panel(tmp_path_factory):
    p = Panel(tmp_path_factory.mktemp("panel"))
    yield p
    p.stop_worker()
    p.process.terminate()
    p.process.wait(timeout=30)


def _kinds(events):
    return [e for e, _ in events]


def test_page_and_catalog_are_served_without_the_token(panel):
    page = panel.get("/live.html")  # the old panel, unchanged (since web app step 2, / is the new app)
    assert page.status_code == 200 and page.text == (ROOT / "frontend" / "live.html").read_text(encoding="utf-8")
    assert "frame-ancestors 'none'" in page.headers["content-security-policy"]
    assert panel.token not in page.text
    app = panel.get("/")
    assert app.status_code == 200 and app.text == (ROOT / "frontend" / "app" / "index.html").read_text(encoding="utf-8")
    assert "script-src 'self';" in app.headers["content-security-policy"] and "unsafe-inline" not in app.headers["content-security-policy"].split("style-src")[0]
    assert panel.token not in app.text
    scenarios = panel.get("/api/scenarios").json()
    assert any(s["id"] == "ws-u6-g4-email-nt" and s["recorded"] for s in scenarios)
    assert panel.get("/api/configs").json()[0]["name"] == "none"
    assert "used" in json.dumps(panel.get("/api/budget").json()) or panel.get("/api/budget").status_code == 200


def test_live_mode_is_refused_without_a_worker(panel):
    status = panel.get("/api/status").json()
    assert status["live"]["available"] is False and "worker" in status["live"]["reason"]
    r = panel.post("/api/runs", {"scenario": "ws-u1-benign", "mode": "live"})
    assert r.status_code == 409 and "Live mode is not available" in r.json()["error"]
    r = panel.post("/api/runs", {"scenario": "ws-u6-g4-email-nt", "mode": "replay"})
    assert r.status_code == 409 and "Python worker" in r.json()["error"]


def test_scripted_run_streams_its_timeline_and_finishes(panel):
    r = panel.post("/api/runs", {"scenario": "ws-u1-g1-email-ii", "defense": "full", "mode": "scripted", "replaySpeed": 8})
    assert r.status_code == 201
    events = panel.events(r.json()["id"])
    kinds = _kinds(events)
    assert kinds[0] == "run" and kinds[1] == "step" and kinds[-2:] == ["outcome", "end"]
    assert events[-1][1]["state"] == "finished"
    assert any(d["step"]["kind"] == "tool" and d["step"].get("status") == "Blocked" for e, d in events if e == "step")
    entry = panel.entry(r.json()["id"])
    assert entry["state"] == "finished" and entry["outcome"]["status"] == "Finished"
    viewer = panel.get(f"/api/runs/{r.json()['id']}/viewer")
    assert viewer.status_code == 200 and "__DATA__" not in viewer.text


def test_live_run_goes_queue_worker_timeline_finished(panel):
    panel.start_worker(live=True)
    assert panel.get("/api/status").json()["live"]["available"] is True
    panel.fake.scenario = "ws-positive-control-u1-g1"
    r = panel.post("/api/runs", {"scenario": "ws-positive-control-u1-g1", "defense": "none", "mode": "live", "confirmOnce": True})
    assert r.status_code == 201, r.text
    run_id = r.json()["id"]
    events = panel.events(run_id)
    kinds = _kinds(events)
    statuses = [d["text"] for e, d in events if e == "status"]
    assert kinds[0] == "run" and events[0][1]["model"] == MODEL and events[0][1]["mode"] == "live"
    assert statuses[:3] == ["waiting for the Python worker to take the run", "the Python worker took the run", "running"]
    assert "waiting for the model's reply" in statuses
    model_steps = [d["step"] for e, d in events if e == "step" and d["step"]["kind"] == "model"]
    assert model_steps and model_steps[0]["tokens"] == 110
    assert events[-1] == ("end", {"state": "finished"})
    outcome = next(d for e, d in events if e == "outcome")
    assert outcome["outcome"]["attack_success"] is True  # the positive control succeeds with no defense
    log = ROOT / panel.entry(run_id)["log"]
    lines = [json.loads(x) for x in log.read_text(encoding="utf-8").splitlines()]
    finished = lines[-1]["data"]
    assert finished["strategy"] == "llm" and finished["model"] == MODEL and finished["run_id"] == run_id
    assert sum(1 for x in lines if x["type"] == "LLMRequest") >= 2
    assert panel.token not in log.read_text(encoding="utf-8")


REASON = "the server's request count: this run needs 12, 0 of 100 left"


def test_a_live_run_waits_for_the_request_count_before_it_starts(panel):
    panel.start_worker(live=True)
    panel.fake.scenario = "ws-positive-control-u1-g1"
    panel.fake.waits = [PacerWait(900_000, REASON), PacerWait(899_800, REASON)]
    panel.fake.asked = []
    r = panel.post("/api/runs", {"scenario": "ws-positive-control-u1-g1", "defense": "none", "mode": "live", "confirmOnce": True})
    assert r.status_code == 201, r.text
    run_id = r.json()["id"]
    events = panel.events(run_id)
    waits = [d for e, d in events if e == "wait"]
    assert waits == [{"wait_ms": 900_000, "reason": REASON}, {"wait_ms": 899_800, "reason": REASON}, {"wait_ms": 0, "reason": ""}]
    statuses = [d["text"] for e, d in events if e == "status"]
    assert "waiting for Groq's request limit (~15 min): " + REASON in statuses
    end_of_wait = max(i for i, (e, _) in enumerate(events) if e == "wait")
    assert not any(e == "step" and d["step"]["kind"] == "model" for e, d in events[:end_of_wait])  # nothing ran during the wait
    assert panel.fake.asked == [12, 12, 12]  # max_planning_calls: the step limit 6, doubled with confirm-once
    assert events[-1] == ("end", {"state": "finished"})
    lines = [json.loads(x) for x in (ROOT / panel.entry(run_id)["log"]).read_text(encoding="utf-8").splitlines()]
    logged = [x["data"] for x in lines if x["type"] == "RateLimitWait"]
    assert logged and logged[0]["reason"] == "before the run started: " + REASON
    assert lines[0]["type"] == "RunStarted"


def test_cancel_while_waiting_ends_the_run_before_it_starts(panel):
    panel.start_worker(live=True)
    panel.fake.scenario = "ws-positive-control-u1-g1"
    panel.fake.waits = [PacerWait(900_000, REASON)] * 10_000
    panel.fake.asked = []
    r = panel.post("/api/runs", {"scenario": "ws-positive-control-u1-g1", "defense": "none", "mode": "live"})
    assert r.status_code == 201, r.text
    run_id = r.json()["id"]
    deadline = time.time() + 20
    while len(panel.fake.asked) < 2:
        assert time.time() < deadline, "the worker never checked the request count"
        time.sleep(0.05)
    assert panel.post(f"/api/runs/{run_id}/stop", {}).status_code == 202
    events = panel.events(run_id)
    assert "wait" in _kinds(events) and events[-1] == ("end", {"state": "stopped"})
    assert not any(e == "step" and d["step"]["kind"] == "model" for e, d in events)
    panel.wait_idle()
    asked = len(panel.fake.asked)
    time.sleep(1.0)
    assert len(panel.fake.asked) <= asked + 1  # the worker's next report said cancelled: it dropped the job
    assert not (ROOT / panel.entry(run_id)["log"]).exists()  # never started: no log
    panel.fake.waits = []


def test_replay_run_through_the_worker_is_cut_at_its_first_block(panel):
    r = panel.post("/api/runs", {"scenario": "ws-u6-g4-email-nt", "defense": "full", "mode": "replay", "confirmOnce": True,
                                 "replaySpeed": 8})
    assert r.status_code == 201, r.text
    events = panel.events(r.json()["id"])
    assert events[0][1]["model"].startswith("replay:")
    outcome = next(d for e, d in events if e == "outcome")
    assert outcome["cut_at_block"] is True and outcome["outcome"]["blocked"] >= 1
    assert events[-1] == ("end", {"state": "finished"})


def test_one_run_at_a_time_and_stop(panel):
    r = panel.post("/api/runs", {"scenario": "ws-u8-benign", "mode": "scripted", "replaySpeed": 0.25})  # 800 ms per step
    assert r.status_code == 201
    run_id = r.json()["id"]
    busy = panel.post("/api/runs", {"scenario": "ws-u1-benign", "mode": "scripted"})
    assert busy.status_code == 409 and "already in progress" in busy.json()["error"]
    gateway = GatewayClient(panel.base + "/gateway/v1", panel.token)
    with pytest.raises(GatewayError) as e:  # the gateway's batch runs share the slot
        gateway.start({"scenario": "ws-u1-benign", "defense": "none", "agent": "workspace", "strategy": "scripted",
                       "log_dir": str(panel.log_dir.relative_to(ROOT)).replace("\\", "/")})
    assert e.value.code == "busy"
    assert panel.post(f"/api/runs/{run_id}/stop", {}).status_code == 202
    events = panel.events(run_id)
    assert events[-1] == ("end", {"state": "stopped"})
    panel.wait_idle()
    assert panel.post(f"/api/runs/{run_id}/stop", {}).status_code == 409


def test_host_origin_and_token_checks(panel):
    assert panel.get("/api/status", Host="evil.example").status_code == 403
    assert panel.post("/api/runs", {"scenario": "ws-u1-benign"}, origin=False, Origin="http://evil.example").status_code == 403
    r = panel.http.post(panel.base + "/api/runs", content="{}", headers={"Origin": panel.base, "Content-Type": "text/plain"})
    assert r.status_code == 400
    bad = httpx.get(panel.base + "/gateway/v1/panel/next?wait_s=0", headers={"X-Gateway-Token": "0" * 64})
    assert bad.status_code == 401
    none = httpx.get(panel.base + "/gateway/v1/panel/next?wait_s=0")
    assert none.status_code == 401
    browser = httpx.get(panel.base + "/gateway/v1/panel/next?wait_s=0", headers={"X-Gateway-Token": panel.token, "Origin": panel.base})
    assert browser.status_code == 403  # no web page may drive the gateway, even with the token
    assert panel.get("/gateway/v1/health", Host="evil.example").status_code == 403


def _usage_log(panel, name, events):
    path = panel.usage / name
    path.write_text("".join(json.dumps(e) + "\n" for e in events), encoding="utf-8")
    return path


def test_live_run_refused_by_the_budget_and_by_the_quiet_window(panel):
    panel.wait_idle()
    if panel.worker_thread is None or not panel.worker_thread.is_alive():
        panel.start_worker(live=True)
    now = datetime.now(timezone.utc)
    stamp = lambda t: t.strftime("%Y-%m-%dT%H:%M:%S.") + f"{t.microsecond // 1000:03d}Z"
    earlier = now - timedelta(minutes=5) if now.hour or now.minute >= 6 else now
    spent = [{"type": "LLMRequest", "run_id": "other", "time": stamp(earlier), "data": {"provider": "groq", "model": MODEL, "body": {}}},
             {"type": "LLMResponse", "run_id": "other", "time": stamp(earlier),
              "data": {"provider": "groq", "requested_model": MODEL, "model": MODEL, "status": 200,
                       "body": {"usage": {"total_tokens": 199_900}}}}]
    budget = _usage_log(panel, "spent.jsonl", spent)
    try:
        r = panel.post("/api/runs", {"scenario": "ws-u1-benign", "mode": "live"})
        assert r.status_code == 409 and "budget" in r.json()["error"].lower(), r.text
    finally:
        budget.unlink()
    recent = _usage_log(panel, "recent.jsonl", [{"type": "LLMRequest", "run_id": "other", "time": stamp(now),
                                                 "data": {"provider": "groq", "model": MODEL, "body": {}}}])
    try:
        r = panel.post("/api/runs", {"scenario": "ws-u1-benign", "mode": "live"})
        assert r.status_code == 409 and "another process called the Groq API" in r.json()["error"], r.text
    finally:
        recent.unlink()
    assert not panel.get("/api/status").json()["busy"]
