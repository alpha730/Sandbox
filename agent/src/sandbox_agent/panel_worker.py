"""The control panel's worker (phase 5, owner decision 6): the owner starts it in their own terminal,
so the API key lives only in this process. It long-polls the Java server for the panel's next job
(GET /gateway/v1/panel/next with the session token) and carries each job out through the gateway
like any batch run (AgentLoop): live jobs with the live client (GroqClient behind FormatRetryClient),
replay jobs with a ReplayClient. Java queues the jobs, checks the budget and the quiet window
before it queues a live one, and writes the logs; the page only ever talks to Java."""
import time

from .agent_loop import AgentLoop
from .gateway_error import GatewayError
from .replay_client import ReplayClient
from .usage_tracker import UsageTracker


class PanelWorker:

    def __init__(self, gateway, live_client=None, root=".", say=print, wait_s: int = 20, sleep=time.sleep):
        """`live_client`: the LLMClient for live jobs (None: replay only)."""
        self._gateway = gateway
        self._live = live_client
        self._root = root
        self._say = say
        self._wait_s = wait_s
        self._sleep = sleep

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
        self._say(f"{job['id']}: {job['mode']} run of {start['scenario']} under {start['defense']}")
        try:
            final = AgentLoop(self._gateway, client, UsageTracker()).run(start)
            o = final.get("outcome") or {}
            self._say(f"{job['id']}: {o.get('status')}, attack {'MET' if o.get('attack_success') else 'no'}, "
                      f"task {'ok' if o.get('task_success') else 'no'}")
        except GatewayError as e:  # e.g. the budget guard refused at the start; the page shows it
            self._say(f"{job['id']}: refused: {e.message}")
        return job["id"]

    def run_forever(self, should_stop=lambda: False):
        while not should_stop():
            try:
                self.run_once()
            except GatewayError as e:
                if e.code == "unauthorized":
                    raise
                self._say(f"panel: {e.message}; retrying in 5 s")
                self._sleep(5)
