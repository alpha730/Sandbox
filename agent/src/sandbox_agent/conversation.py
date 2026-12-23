import hashlib

from . import canonical_json
from .gateway_error import HarnessError


def context_sha256(messages: list) -> str:
    """Design §4.11: SHA-256 (hex) of the canonical JSON of the whole message array."""
    return hashlib.sha256(canonical_json.dump_bytes(messages)).hexdigest()


class Conversation:
    """The agent's copy of the conversation (design D2): exactly the messages the gateway lists, appended
    in order; after every response its SHA-256 must equal the gateway's context_sha256."""

    def __init__(self):
        self.messages = []

    def extend(self, messages: list, expected_sha256: str) -> None:
        self.messages.extend(messages)
        actual = context_sha256(self.messages)
        if actual != expected_sha256:
            raise HarnessError(f"conversation differs from the gateway's context (sha256 {actual} != {expected_sha256})")
