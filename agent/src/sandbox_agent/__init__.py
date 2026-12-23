"""The Python agent of the Agent Security Sandbox port (design docs/java-python-design.md).

It holds the conversation and calls the model; the Java Tool Gateway runs the engine, the
defenses, the tools and the audit log. Only groq_client.GroqClient reads the API key.
"""
