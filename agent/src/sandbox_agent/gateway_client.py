"""A typed client for the Tool Gateway (design §4), over HTTP to 127.0.0.1. The session token comes
from the environment variable SANDBOX_GATEWAY_TOKEN (or is passed in); it is sent only in the
X-Gateway-Token header and never logged, printed or shown by repr(). No Origin header is ever sent."""
import os
import urllib.parse

import httpx

from . import canonical_json
from .gateway_error import GatewayError

TOKEN_ENV = "SANDBOX_GATEWAY_TOKEN"
PROTOCOL = 1


class GatewayClient:

    def __init__(self, base_url: str, token: str = None, http: httpx.Client = None, timeout_s: float = 1200.0):
        self.base_url = base_url.rstrip("/")
        token = token if token is not None else os.environ.get(TOKEN_ENV, "")
        if not token:
            raise GatewayError(0, "unauthorized", f"no gateway token: set {TOKEN_ENV} (the gateway wrote it to logs/.gateway-token)")
        self.__token = token
        # A step can take as long as the engine needs; reads wait long (the agent timeout is 15 minutes).
        self._http = http or httpx.Client(timeout=httpx.Timeout(timeout_s, connect=10.0))

    def __repr__(self):
        return f"GatewayClient({self.base_url!r})"

    __str__ = __repr__

    def close(self):
        self._http.close()

    def _send(self, method: str, path: str, body=None, expect=(200,)):
        headers = {"X-Gateway-Token": self.__token}
        content = None
        if body is not None:
            headers["Content-Type"] = "application/json"
            content = canonical_json.dump_bytes(body)
        r = self._http.request(method, self.base_url + path, headers=headers, content=content)
        if r.status_code in expect:
            return canonical_json.loads(r.text) if r.text else None
        try:
            error = canonical_json.loads(r.text).get("error", {})
        except (ValueError, AttributeError):
            error = {}
        raise GatewayError(r.status_code, error.get("code", "http_error"), error.get("message", r.text[:300]), error.get("retry_after_s"))

    def health(self) -> dict:
        h = self._send("GET", "/health")
        if h.get("protocol") != PROTOCOL:
            raise GatewayError(0, "protocol", f"the gateway speaks protocol {h.get('protocol')}, this agent {PROTOCOL}")
        return h

    def plans(self, body: dict) -> dict:
        return self._send("POST", "/plans", body)

    def start(self, body: dict) -> dict:
        return self._send("POST", "/runs", body, expect=(201,))

    def status(self, run_id: str) -> dict:
        return self._send("GET", f"/runs/{run_id}")

    def step(self, run_id: str, step: int, text: str, tool_calls: list, plan_time_ns: int) -> dict:
        return self._send("POST", f"/runs/{run_id}/steps",
                          {"step": step, "text": text, "tool_calls": [c.to_step() for c in tool_calls], "plan_time_ns": plan_time_ns})

    def abort(self, run_id: str, reason: str, message: str, detail: dict = None) -> dict:
        body = {"reason": reason, "message": message}
        if detail is not None:
            body["detail"] = detail
        return self._send("POST", f"/runs/{run_id}/abort", body)

    def post_event(self, run_id: str, event_type: str, data: dict) -> None:
        self._send("POST", f"/runs/{run_id}/events", {"type": event_type, "data": data}, expect=(204,))

    def panel_next(self, wait_s: int, live: bool, model: str) -> dict:
        """The control panel's next job ({"id", "mode", "start"}) or None, waiting up to wait_s on the server."""
        query = urllib.parse.urlencode({"wait_s": wait_s, "live": "1" if live else "0", "model": model})
        return self._send("GET", "/panel/next?" + query).get("job")

    def panel_waiting(self, job_id: str, wait_ms: int, reason: str) -> bool:
        """Reports that a taken live job waits for the provider's request count; True if the job was cancelled."""
        return bool(self._send("POST", f"/panel/jobs/{urllib.parse.quote(job_id, safe='')}/waiting",
                               {"wait_ms": int(wait_ms), "reason": reason}).get("cancelled"))

    def panel_refused(self, job_id: str, message: str) -> None:
        """The worker cannot run a job it took; the panel ends it as an error with this message."""
        self._send("POST", f"/panel/jobs/{urllib.parse.quote(job_id, safe='')}/refused", {"message": message})

    def rate_limits(self, model: str) -> dict:
        """The provider's x-ratelimit-* headers from the newest logged reply for `model` (found, headers, age_ms)."""
        return self._send("GET", "/rate-limits?model=" + urllib.parse.quote(model, safe="/"))

    def budget(self, llm_config: str) -> dict:
        return self._send("GET", "/budget?llm_config=" + urllib.parse.quote(llm_config, safe="/"))
