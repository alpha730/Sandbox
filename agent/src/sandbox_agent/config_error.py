class ConfigError(Exception):
    """A configuration file is missing, malformed or invalid: "<file>: <field>: <problem>" (as C++)."""

    def __init__(self, file: str, field: str, problem: str):
        super().__init__(f"{file}: {field}: {problem}" if field else f"{file}: {problem}")
        self.file = file
        self.field = field
        self.problem = problem
