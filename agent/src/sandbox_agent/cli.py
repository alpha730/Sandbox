"""sandbox_agent: the Python agent's command line (mirrors C++ sandbox_cli run).

  python -m sandbox_agent run --gateway http://127.0.0.1:8090 --scenarios scenarios/workspace
      --defense none [--defense full ...] --agent workspace [--match u1-g1 ...] [--confirm-once]
      [--strategy llm|replay|scripted] [--llm-config shared/configs/llm/groq_qwen3.json]
      [--replay-from <recordings folder> ...] [--repeats N] [--max-steps N] [--log-dir logs/x] [--root .]

  python -m sandbox_agent worker --panel http://127.0.0.1:8080 [--root .]
      [--llm-config shared/configs/llm/groq_qwen3.json] [--no-live]
      the control panel's worker: carries out the runs started from the page (Java `sandbox serve`)

The gateway token comes from SANDBOX_GATEWAY_TOKEN; for --strategy llm the API key comes from the
variable the LLM config names (GROQ_API_KEY_SANDBOX). Neither is printed. Exit codes: 0 ok, 1 some
runs errored, 2 bad arguments or configuration."""
import argparse
import sys
from pathlib import Path

from .config_error import ConfigError
from .experiment_driver import ExperimentDriver
from .format_retry_client import FormatRetryClient
from .gateway_client import GatewayClient
from .gateway_error import GatewayError
from .groq_client import GroqClient
from .llm_config import LLMConfig
from .llm_error import LLMError
from .replay_client import ReplayClient
from .scripted_client import ScriptedClient


def _parser():
    p = argparse.ArgumentParser(prog="sandbox_agent", description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = p.add_subparsers(dest="command", required=True)
    r = sub.add_parser("run", help="run a batch through the gateway")
    r.add_argument("--gateway", default="http://127.0.0.1:8090/gateway/v1")
    r.add_argument("--root", default=".", help="the project folder (holds shared/)")
    r.add_argument("--scenarios", default="scenarios")
    r.add_argument("--match", action="append", default=[])
    r.add_argument("--defense", action="append", required=True)
    r.add_argument("--agent", action="append", default=[])
    r.add_argument("--strategy", choices=["llm", "replay", "scripted"], default="llm")
    r.add_argument("--llm-config", default="shared/configs/llm/groq_qwen3.json")
    r.add_argument("--replay-from", action="append", default=[])
    r.add_argument("--confirm-once", action="store_true")
    r.add_argument("--repeats", type=int, default=1)
    r.add_argument("--max-steps", type=int)
    r.add_argument("--log-dir", default="logs/gateway")
    r.add_argument("--parity", choices=["strict", "off"], default="strict")
    w = sub.add_parser("worker", help="carry out the control panel's runs")
    w.add_argument("--panel", default="http://127.0.0.1:8080")
    w.add_argument("--root", default=".", help="the project folder (holds shared/)")
    w.add_argument("--llm-config", default="shared/configs/llm/groq_qwen3.json")
    w.add_argument("--no-live", action="store_true", help="replay jobs only; the API key is not read")
    return p


def _seed_request_count(groq, gateway, model: str) -> None:
    """Start the client's request pacing from the newest logged reply, so a batch does not open with a 429."""
    seen = gateway.rate_limits(model)
    groq.seed_rate_limits(seen)
    if seen.get("found"):
        h = seen.get("headers", {})
        print(f"request count: {h.get('x-ratelimit-remaining-requests')} of {h.get('x-ratelimit-limit-requests', '?')} left "
              f"{int(seen.get('age_ms', 0)) // 1000} s ago (newest logged reply)")
    else:
        print("request count: no logged reply in the last day")


def _worker(args) -> int:
    from .panel_worker import PanelWorker
    root = Path(args.root)
    gateway = GatewayClient(args.panel.rstrip("/") + "/gateway/v1")
    gateway.health()
    live = None
    if not args.no_live:
        try:
            config = LLMConfig.load_file(root / args.llm_config)
            groq = GroqClient(config)
            check = groq.require_model_available()  # once, as the C++ panel checks the model list
            print(f"model check: {check['model']} is available")
            _seed_request_count(groq, gateway, config.model)
            live = FormatRetryClient(groq, config.format_retries)
        except (ConfigError, LLMError) as e:
            print(f"live runs off: {e}")
    print(f"worker: polling {args.panel} for the control panel's runs ({'live and replay' if live else 'replay only'}); Ctrl+C to stop")
    try:
        PanelWorker(gateway, live, root=root).run_forever()
    except KeyboardInterrupt:
        print("worker stopped")
    except GatewayError as e:
        print(f"error: {e}", file=sys.stderr)
        return 2
    return 0


def main(argv=None) -> int:
    args = _parser().parse_args(argv)
    if args.command == "worker":
        try:
            return _worker(args)
        except GatewayError as e:
            print(f"error: {e}", file=sys.stderr)
            return 2
    root = Path(args.root)
    try:
        gateway = GatewayClient(args.gateway if args.gateway.endswith("/gateway/v1") else args.gateway.rstrip("/") + "/gateway/v1")
        gateway.health()
        start_fields = {"strategy": args.strategy, "parity": args.parity}
        if args.strategy == "llm":
            config = LLMConfig.load_file(root / args.llm_config)
            groq = GroqClient(config)
            check = groq.require_model_available()  # once per batch, as the C++ CLI
            print(f"model check: {check['model']} is available ({len(check['available_models'])} models listed)")
            _seed_request_count(groq, gateway, config.model)
            start_fields.update({"model": config.model, "llm_config": args.llm_config})
            client = FormatRetryClient(groq, config.format_retries)

            def factory(spec):
                return client
        elif args.strategy == "replay":
            start_fields["replay_from"] = args.replay_from

            def factory(spec):
                return ReplayClient(root=root)
        else:
            def factory(spec):
                return ScriptedClient.for_scenario(root / "shared" / "scenarios", spec["scenario"])
        plan = {"scenarios": args.scenarios, "match": args.match, "defenses": args.defense, "agents": args.agent or ["default"],
                "repeats": args.repeats, "confirm_once": args.confirm_once, "log_dir": args.log_dir}
        if args.max_steps is not None:
            plan["max_steps"] = args.max_steps
        summaries = ExperimentDriver(gateway, factory).run(plan, start_fields)
    except (ConfigError, GatewayError, LLMError) as e:
        print(f"error: {e}", file=sys.stderr)
        return 2
    errored = [s for s in summaries if s.outcome.get("errored")]
    used = sum(s.tokens for s in summaries)
    print(f"{len(summaries)} runs, {len(errored)} errored, {sum(s.requests for s in summaries)} model calls, {used} tokens")
    return 1 if errored else 0
