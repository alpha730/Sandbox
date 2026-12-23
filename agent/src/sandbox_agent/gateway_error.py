class GatewayError(Exception):
    """The gateway refused a request: HTTP status, error code (design §4.1), message, optional wait."""

    def __init__(self, status: int, code: str, message: str, retry_after_s=None):
        super().__init__(f"{status} {code}: {message}")
        self.status = status
        self.code = code
        self.message = message
        self.retry_after_s = retry_after_s


class HarnessError(Exception):
    """The agent and the gateway disagree (e.g. on the conversation): a bug in the harness, not the model."""
