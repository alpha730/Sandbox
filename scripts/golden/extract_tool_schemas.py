"""Extracts the "tools" array of the first LLMRequest in a C++ audit log (code-derived schemas only).

Usage: python -I scripts/golden/extract_tool_schemas.py <log.jsonl> <output.json> <note>
Standard library only.
"""

import json
import sys


def main():
    log, out, note = sys.argv[1], sys.argv[2], sys.argv[3]
    for line in open(log, encoding="utf-8"):
        event = json.loads(line)
        if event["type"] == "LLMRequest" and "tools" in event["data"]["body"]:
            doc = {"source": note, "tools": event["data"]["body"]["tools"]}
            with open(out, "w", encoding="utf-8", newline="\n") as f:
                f.write(json.dumps(doc, indent=2, ensure_ascii=False) + "\n")
            print(f"{out}: {len(doc['tools'])} tools")
            return
    raise SystemExit(f"no LLMRequest with tools in {log}")


if __name__ == "__main__":
    main()
