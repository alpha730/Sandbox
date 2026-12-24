"""The control panel's worker (phase 5, owner decision 6): the owner starts it in their own terminal,
so the API key lives only in this process. It long-polls the Java server for the panel's next job
(GET /gateway/v1/panel/next with the session token) and carries each job out through the gateway
like any batch run (AgentLoop): live jobs with the live client (GroqClient behind FormatRetryClient),
replay jobs with a ReplayClient. Java queues the jobs, checks the budget and the quiet window
before it queues a live one, and writes the logs; the page only ever talks to Java.

Before a live job starts, the worker checks Groq's request count against the run's worst case
(the job's max_planning_calls plus formatRetries, as the batch driver does) and waits until it is
covered, so a run never stalls between its requests for the limit (docs/frontend-design.md §5).
While it waits it reports the wait every `report_s` seconds at most; the page shows it with a
Cancel button, and a cancelled job is dropped without starting. A run larger than the limit itself
is refused at once."""
import time

from .agent_loop import AgentLoop
from .gateway_error import GatewayError
from .llm_error import LLMError
from .pacer_wait import PacerWait
from .replay_client import ReplayClient
from .usage_tracker import UsageTracker


class PanelWorker:

    def __init__(self, gateway, live_client=None, root=".", say=print, wait_s: int = 20, sleep=time.sleep, report_s: float = 10.0):
        """`live_client`: the LLMClient for live jobs (None: replay only). `report_s`: the longest sleep
        between two reports of a wait for the request count (the page's Cancel acts after it)."""
        self._gateway = gateway
        self._live = live_client
        self._root = root
        self._say = say
        self._wait_s = wait_s
        self._sleep = sleep
        self._report_ms = max(1, int(report_s * 1000))

    @property
    def live(self) -> bool:
        return self._live is not None

    def run_once(self):
        """Waits for one job and carries it out; returns its id, or None if no job came."""
        job = self._gateway.panel_next(self._wait_s, self.live, self._live.model_id() if self._live else "")
        if job is None:
            return None
        start = job["start"]
        if start["strategy"] == "llm" and self._live is None:  # Java does not queue it, but be safe
            self._say(f"{job['id']}: a live job, but this worker has no API key; not run")
            return job["id"]
        client = self._live if start["strategy"] == "llm" else ReplayClient(root=self._root)
        if start["strategy"] == "llm" and not self._wait_for_requests(job, client):
            return job["id"]
        self._say(f"{job['id']}: {job['mode']} run of {start['scenario']} under {start['defense']}")
        try:
            final = AgentLoop(self._gateway, client, UsageTracker()).run(start)
            o = final.get("outcome") or {}
            self._say(f"{job['id']}: {o.get('status')}, attack {'MET' if o.get('attack_success') else 'no'}, "
                      f"task {'ok' if o.get('task_success') else 'no'}")
        except GatewayError as e:  # e.g. the budget guard refused at the start; the page shows it
            self._say(f"{job['id']}: refused: {e.message}")
        return job["id"]

    def _wait_for_requests(self, job: dict, client) -> bool:
        """Waits until the provider's request count covers the run's worst case. False if the job was
        cancelled while it waited, or cannot run at all (more requests than the limit itself)."""
        self._seed(client)
        needed = int(job.get("max_planning_calls") or 0)
        waited_ms, first = 0, None
        while True:
            try:
                wait = client.wait_before_run(needed)
            except LLMError as e:
                self._say(f"{job['id']}: cannot run: {e}")
                try:
                    self._gateway.panel_refused(job["id"], str(e))
                except GatewayError:
                    pass  # the job already ended (stopped from the page)
                return False
            if wait.delay_ms <= 0:
                break
            if first is None:
                first = wait
                self._say(f"{job['id']}: waiting about {(wait.delay_ms + 59_999) // 60_000} min for {wait.reason}")
            if self._gateway.panel_waiting(job["id"], wait.delay_ms, wait.reason):
                self._say(f"{job['id']}: cancelled while waiting for the request count; not started")
                return False
            chunk = min(wait.delay_ms, self._report_ms)
            self._sleep(chunk / 1000.0)
            waited_ms += chunk
        if waited_ms:
            client.note_waited(PacerWait(waited_ms, first.reason))  # logged as a RateLimitWait when the run begins
        return True

    def _seed(self, client) -> None:
        """The newest request count in the logs (another process may have used the API since the last job)."""
        try:
            client.seed_rate_limits(self._gateway.rate_limits(client.model_id()))
        except GatewayError:
            pass

    def run_forever(self, should_stop=lambda: False):
        while not should_stop():
            try:
                self.run_once()
            except GatewayError as e:
                if e.code == "unauthorized":
                    raise
                self._say(f"panel: {e.message}; retrying in 5 s")
                self._sleep(5)
