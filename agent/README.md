# Python agent (`sandbox_agent`)

Holds the conversation and calls the model; the Java Tool Gateway (`backend/`) runs the engine, the
defenses, the tools and the audit log (design `docs/java-python-design.md`). Only `GroqClient` reads
the API key (from `GROQ_API_KEY_SANDBOX`); the gateway token comes from `SANDBOX_GATEWAY_TOKEN`.
Neither is ever printed, logged or sent to Java.

```
python -m venv agent/.venv
agent/.venv/Scripts/python -m pip install -r agent/requirements.txt     # httpx and pytest only

cd backend && gradlew installDist && cd ..                              # the gateway the tests start
cd agent && .venv/Scripts/python -m pytest -q                          # no network, no key

# a batch (from the project folder), with a gateway running:
PYTHONPATH=agent/src SANDBOX_GATEWAY_TOKEN=$(cat logs/.gateway-token) \
  agent/.venv/Scripts/python -m sandbox_agent run --gateway http://127.0.0.1:8090 \
  --scenarios scenarios/workspace --match u1-g1 --defense none --agent workspace --confirm-once \
  --strategy llm|replay|scripted [--llm-config shared/configs/llm/groq_qwen3.json] [--replay-from <folder>]
```

Set `SANDBOX_CPP_LOGS` (folders separated by `;` on Windows, `:` elsewhere) to sweep the full C++
live logs in the canonical-JSON and request-parity tests.
