class LLMError(Exception):
    """No usable reply from the model after the retries; the run is reported as errored (abort llm_error)."""
