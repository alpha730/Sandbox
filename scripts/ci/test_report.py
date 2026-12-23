"""CI test report: totals, every failed test as a GitHub annotation, the slowest test classes.

    python scripts/ci/test_report.py backend/build/test-results/test backend/build-output.txt
    python scripts/ci/test_report.py agent/build agent/build-output.txt          (pytest --junitxml)

Annotations are readable in the run page (and through the public API without logs access). If
there are no test results, the last lines of the Gradle output are reported instead, so a build
that failed before the tests still says why. Standard library only.
"""
import glob
import os
import sys
import xml.etree.ElementTree as ET

MAX_ANNOTATIONS = 20


def escape(text: str) -> str:
    """GitHub workflow-command escaping for the message part."""
    return text.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")


def main() -> int:
    results, output = sys.argv[1], sys.argv[2]
    files = sorted(glob.glob(os.path.join(results, "*.xml")))
    if not files:
        tail = ""
        if os.path.exists(output):
            with open(output, encoding="utf-8", errors="replace") as f:
                tail = "".join(f.readlines()[-40:])
        print(f"::error title=no test results::the build failed before the tests ran.%0A{escape(tail)}")
        return 0
    total = skipped = failed = 0
    slow = []
    notes = 0
    suites = []
    for path in files:
        root = ET.parse(path).getroot()
        suites += [root] if root.tag == "testsuite" else list(root.iter("testsuite"))  # Gradle / pytest JUnit files
    for suite in suites:
        total += int(suite.get("tests", 0))
        skipped += int(suite.get("skipped", 0))
        failed += int(suite.get("failures", 0)) + int(suite.get("errors", 0))
        slow.append((float(suite.get("time", 0)), suite.get("name", "")))
        for case in suite.iter("testcase"):
            for bad in list(case.iter("failure")) + list(case.iter("error")):
                if notes < MAX_ANNOTATIONS:
                    text = (bad.get("message") or "") + "\n" + "\n".join((bad.text or "").splitlines()[:12])
                    print(f"::error title={case.get('classname')} > {case.get('name')}::{escape(text[:3000])}")
                notes += 1
    print(f"tests {total}, skipped {skipped}, failed {failed}")
    slowest = ", ".join(f"{name.rsplit('.', 1)[-1]} {t:.0f}s" for t, name in sorted(slow, reverse=True)[:5])
    print(f"::notice title=tests {total}, skipped {skipped}, failed {failed}::slowest classes: {slowest}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
