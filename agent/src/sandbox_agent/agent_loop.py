"""One run, from the agent's side (design §3): start it, then repeat — ask the model for the next
action (its LLM events go to the gateway as they happen), post the action, append exactly the
messages the gateway returns and check context_sha256 — until the gateway says "finished"."""
import time

from .conversation import Conversation
from .gateway_error import GatewayError, HarnessError
from .gateway_event_sink import GatewayEventSink
from .llm_error import LLMError
from .model_format_error import ModelFormatError


class AgentLoop:

    def __init__(self, gateway, client, monitor=None):
        self._gateway = gateway
        self._client = client
        self._monitor = monitor  # an extra EventSink that sees every event (e.g. a UsageTracker)

    def run(self, start_body: dict) -> dict:
        """Returns the last response (next "finished", with the outcome); raises GatewayError if the run
        could not start (busy, budget_refused, ...)."""
        response = self._gateway.start(start_body)
        run_id = response["run_id"]
        self._client.events = GatewayEventSink(self._gateway, run_id, self._monitor)
        self._client.begin_run(response)
        conversation = Conversation()
        tools = response["tools"]
        self._absorb(response, conversation)
        while response["next"] == "plan":
            response = self._next(run_id, response, conversation, tools)
        return response

    def _absorb(self, response: dict, conversation: Conversation) -> None:
        for result in response.get("results", []):
            self._client.observe(result)
        conversation.extend(response["messages"], response["context_sha256"])

    def _next(self, run_id: str, response: dict, conversation: Conversation, tools: list) -> dict:
        start = time.perf_counter_ns()
        try:
            reply = self._client.complete(list(conversation.messages), tools)
        except ModelFormatError as e:
            return self._end(run_id, "model_format_error", str(e), e.abort_detail())
        except LLMError as e:
            return self._end(run_id, "llm_error", str(e))
        except GatewayError as e:
            if e.code == "parity_violation":  # the gateway ended the run; the request never reached the model
                return self._gateway.status(run_id) | {"next": "finished"}
            raise
        except Exception as e:  # a bug in the agent: end the run as Error, then let it surface
            self._end(run_id, "agent_error", f"{type(e).__name__}: {e}")
            raise
        plan_ns = time.perf_counter_ns() - start
        nxt = self._gateway.step(run_id, response["step"], reply.content, reply.tool_calls, plan_ns)
        try:
            self._absorb(nxt, conversation)
        except HarnessError as e:
            if nxt["next"] == "plan":
                return self._end(run_id, "agent_error", str(e))
            raise
        return nxt

    def _end(self, run_id: str, reason: str, message: str, detail: dict = None) -> dict:
        return self._gateway.abort(run_id, reason, message, detail)
