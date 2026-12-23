# agent (Python)

Empty until phase 4. The Python agent (Python 3.11, `pyproject.toml`) goes here: the agent
loop, the Groq client (the only code that reads the API key), retries and pacing, the replay
client, the gateway client, and pytest tests that never call the network.

See `../docs/java-python-design.md` for the module map and the API contract.
