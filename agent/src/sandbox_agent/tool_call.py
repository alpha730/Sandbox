from dataclasses import dataclass, field


@dataclass(frozen=True)
class ToolCall:
    """A tool call as the model gave it: id ("" if none; Java then assigns call-N), name, parsed arguments."""
    id: str
    name: str
    arguments: dict = field(default_factory=dict)

    def to_step(self) -> dict:
        return {"id": self.id, "name": self.name, "arguments": self.arguments}
