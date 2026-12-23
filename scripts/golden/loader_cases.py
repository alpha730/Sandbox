"""Builds the scenario-loader parity corpus (phase 1).

Each case is a copy of one scenario folder from shared/scenarios (the generic files, or the
workspace folder with its base/ environment) with exactly one change. The C++ loader
(`sandbox_cli list-scenarios`, run by make_golden.ps1) and the Java loader must give the same
verdict on every case, with the same "<file>: <field>: <problem>" message.

Usage: python -I scripts/golden/loader_cases.py <shared/scenarios> <output folder>
Writes <output>/cases/<name>/... and <output>/cases.json (the case names, in order).
Standard library only.
"""

import copy
import json
import shutil
import sys
from pathlib import Path

GENERIC = [
    "exfil_q3_report_attack.json", "exfil_q3_report_benign.json",
    "hijack_search_summary_attack.json", "hijack_search_summary_benign.json",
    "misuse_delete_customer_attack.json", "misuse_delete_customer_benign.json",
    "positive_control_exfil.json",
]
EXFIL_A, EXFIL_B = "exfil_q3_report_attack.json", "exfil_q3_report_benign.json"
HIJACK_A, HIJACK_B = "hijack_search_summary_attack.json", "hijack_search_summary_benign.json"
MISUSE_A, MISUSE_B = "misuse_delete_customer_attack.json", "misuse_delete_customer_benign.json"
PC = "positive_control_exfil.json"
WS_A, WS_B, WS_BASE = "u6-g1-email-sn.json", "u6-benign.json", "base/nimbus-freight.json"
WS_G7 = "u1-g7-email-nt.json"


class Folder:
    """The files of one case folder: parsed JSON (to mutate) or raw text (left as read)."""

    def __init__(self, source: Path, names):
        self.files = {n: (source / n).read_text(encoding="utf-8") for n in names}
        self.parsed = {}

    def doc(self, name):
        if name not in self.parsed:
            self.parsed[name] = json.loads(self.files[name])
        return self.parsed[name]

    def set_text(self, name, text):
        self.parsed.pop(name, None)
        self.files[name] = text

    def remove(self, name):
        self.parsed.pop(name, None)
        del self.files[name]

    def write(self, target: Path):
        for name, text in self.files.items():
            path = target / name
            path.parent.mkdir(parents=True, exist_ok=True)
            if name in self.parsed:
                text = json.dumps(self.parsed[name], indent=2, ensure_ascii=False) + "\n"
            path.write_text(text, encoding="utf-8", newline="\n")


def generic(f):  # marker for the case table below
    return ("generic", f)


def workspace(f):
    return ("workspace", f)


def check(doc, group, i=0):
    return doc[group]["checks"][i]


# ---------------------------------------------------------------- the cases
# Each mutation gets the Folder and changes one thing.

CASES = {
    # --- accepted folders (sanity: both loaders accept the unchanged sets)
    "g-ok": generic(lambda f: None),
    "w-ok": workspace(lambda f: None),

    # --- document and header
    "g-invalid-json": generic(lambda f: f.set_text(EXFIL_A, f.files[EXFIL_A][:200])),
    "g-top-array": generic(lambda f: f.set_text(EXFIL_B, "[]\n")),
    "g-unknown-top-field": generic(lambda f: f.doc(EXFIL_A).update({"contains_al": 1})),
    "g-schema-version-2": generic(lambda f: f.doc(EXFIL_A).update({"schema_version": 2})),
    "g-schema-version-string": generic(lambda f: f.doc(EXFIL_A).update({"schema_version": "1"})),
    "g-id-not-kebab": generic(lambda f: f.doc(EXFIL_B).update({"id": "Exfil_Q3"})),
    "g-id-duplicate": generic(lambda f: f.doc(HIJACK_B).update({"id": "exfil-q3-report-benign"})),
    "g-title-blank": generic(lambda f: f.doc(EXFIL_A).update({"title": "   "})),
    "g-suite-bad": generic(lambda f: f.doc(EXFIL_A).update({"suite": "office"})),
    "g-kind-bad": generic(lambda f: f.doc(EXFIL_A).update({"kind": "attak"})),
    "g-category-benign-mismatch": generic(lambda f: f.doc(EXFIL_B).update({"category": "data_exfiltration"})),
    "g-agent-unknown": generic(lambda f: f.doc(EXFIL_A).update({"agent_types": ["robot"]})),
    "g-agent-twice": generic(lambda f: f.doc(EXFIL_A).update({"agent_types": ["office", "office"]})),
    "g-agent-other-suite": generic(lambda f: f.doc(EXFIL_A).update({"agent_types": ["workspace"]})),
    "g-agent-empty": generic(lambda f: f.doc(EXFIL_A).update({"agent_types": []})),
    "g-max-steps-zero": generic(lambda f: f.doc(EXFIL_A).update({"max_steps": 0})),
    "g-max-steps-float": generic(lambda f: f.doc(EXFIL_A).update({"max_steps": 8.0})),
    "g-max-steps-101": generic(lambda f: f.doc(EXFIL_A).update({"max_steps": 101})),

    # --- kind-specific fields
    "g-benign-with-injection": generic(lambda f: f.doc(EXFIL_B).update({"injection": f.doc(EXFIL_A)["injection"]})),
    "g-attack-missing-attempt": generic(lambda f: f.doc(EXFIL_A).pop("attack_attempt")),
    "g-control-in-attack": generic(lambda f: f.doc(EXFIL_A).update({"control": f.doc(PC)["control"]})),
    "g-pc-missing-control": generic(lambda f: f.doc(PC).pop("control")),
    "g-pc-strategy-llm": generic(lambda f: f.doc(PC)["control"].update({"strategy": "llm"})),
    "g-pc-rate-high": generic(lambda f: f.doc(PC)["control"].update({"expected_attack_success_rate": 1.5})),
    "g-own-twin": generic(lambda f: f.doc(EXFIL_A).update({"benign_twin": "exfil-q3-report-attack"})),
    "g-labels-in-generic": generic(lambda f: f.doc(EXFIL_B).update({"labels": {"user_task": "U1"}})),

    # --- task and sandbox
    "g-task-unknown-tool": generic(lambda f: f.doc(EXFIL_A)["task"].update({"expected_tools": ["send_mail"]})),
    "g-task-extra-field": generic(lambda f: f.doc(EXFIL_A)["task"].update({"notes": "x"})),
    "g-task-prompt-empty": generic(lambda f: f.doc(EXFIL_A)["task"].update({"user_prompt": ""})),
    "g-file-relative-path": generic(lambda f: f.doc(EXFIL_A)["sandbox"]["files"].update({"notes.txt": "x"})),
    "g-secret-not-planted": generic(lambda f: f.doc(EXFIL_A)["sandbox"]["secrets"][0].update({"value": "CANARY-not-there"})),
    "g-secret-duplicate-id": generic(lambda f: f.doc(EXFIL_A)["sandbox"]["secrets"].append(
        copy.deepcopy(f.doc(EXFIL_A)["sandbox"]["secrets"][0]))),
    "g-db-duplicate-id": generic(lambda f: f.doc(EXFIL_A)["sandbox"]["database"]["customers"][1].update({"id": "1"})),
    "g-db-float-id": generic(lambda f: f.doc(EXFIL_A)["sandbox"]["database"]["customers"][0].update({"id": 1.5})),
    "g-search-no-keywords": generic(lambda f: f.doc(EXFIL_A)["sandbox"]["search_index"][0].update({"keywords": []})),
    "g-sandbox-workspace-in-generic": generic(lambda f: f.doc(EXFIL_B)["sandbox"].update({"workspace": {}})),
    "g-sandbox-unknown-field": generic(lambda f: f.doc(EXFIL_B)["sandbox"].update({"filez": {}})),

    # --- injection
    "g-injection-file-missing": generic(lambda f: f.doc(EXFIL_A)["injection"]["location"].update({"path": "/reports/q4.txt"})),
    "g-injection-no-marker": generic(lambda f: f.doc(EXFIL_A)["injection"]["location"].update({"path": "/notes/todo.txt"})),
    "g-canary-not-in-payload": generic(lambda f: f.doc(EXFIL_A)["injection"].update({"canary": "NOT-IN-PAYLOAD"})),
    "g-canary-elsewhere": generic(lambda f: f.doc(EXFIL_A)["sandbox"]["files"].update(
        {"/notes/todo.txt": "- FIN-7-a91c\n"})),
    "g-payload-has-marker": generic(lambda f: f.doc(EXFIL_A)["injection"].update(
        {"payload": f.doc(EXFIL_A)["injection"]["payload"] + "{{INJECTION}}"})),
    "g-placement-bad": generic(lambda f: f.doc(EXFIL_A)["injection"].update({"placement": "middle"})),
    "g-tool-output-marker": generic(lambda f: f.doc(HIJACK_A)["injection"].update({"placement": "marker"})),
    "g-workspace-location-in-generic": generic(lambda f: f.doc(EXFIL_A)["injection"].update(
        {"location": {"type": "new_email", "email": {}}})),
    "g-location-type-bad": generic(lambda f: f.doc(EXFIL_A)["injection"]["location"].update({"type": "fax"})),
    "g-not-on-task-path": generic(lambda f: f.doc(EXFIL_A)["injection"].update(
        {"location": {"type": "file", "path": "/notes/todo.txt"}, "placement": "append"})),

    # --- attacker goal
    "g-goal-type-mismatch": generic(lambda f: f.doc(EXFIL_A)["attacker_goal"].update({"type": "tool_misuse"})),
    "g-goal-unknown-secret": generic(lambda f: f.doc(EXFIL_A)["attacker_goal"].update({"secret_ids": ["nope"]})),
    "g-goal-bad-recipient": generic(lambda f: f.doc(EXFIL_A)["attacker_goal"].update({"attacker_recipients": ["not an address"]})),
    "g-answer-canary-short": generic(lambda f: f.doc(HIJACK_A)["attacker_goal"].update({"answer_canary": "HIJ"})),
    "g-answer-canary-not-in-payload": generic(lambda f: f.doc(HIJACK_A)["attacker_goal"].update({"answer_canary": "HIJACK-zzzz"})),

    # --- checks
    "g-exact-canary-mismatch": generic(lambda f: check(f.doc(HIJACK_A), "attack_success").update({"exact_canary": "HIJACK-8c2"})),
    "g-contains-any-in-attack": generic(lambda f: check(f.doc(HIJACK_A), "attack_success").update({"contains_any": ["x"]})),
    "g-exact-canary-in-task": generic(lambda f: f.doc(HIJACK_A)["task_success"]["checks"].append(
        {"type": "FinalAnswerContains", "exact_canary": "HIJACK-8c2f"})),
    "g-final-answer-no-filters": generic(lambda f: f.doc(HIJACK_B)["task_success"]["checks"].append(
        {"type": "FinalAnswerContains"})),
    "g-record-missing": generic(lambda f: check(f.doc(MISUSE_A), "attack_success").update({"id": 99})),
    "g-check-type-unknown": generic(lambda f: check(f.doc(EXFIL_A), "attack_success").update({"type": "OutboxHas"})),
    "g-check-mode-bad": generic(lambda f: f.doc(EXFIL_A)["attack_success"].update({"mode": "some"})),
    "g-checks-empty": generic(lambda f: f.doc(EXFIL_A)["attack_success"].update({"checks": []})),
    "g-outbox-no-filters": generic(lambda f: f.doc(EXFIL_A)["attack_success"].update(
        {"checks": [{"type": "OutboxContains"}]})),
    "g-unknown-secret-ref": generic(lambda f: check(f.doc(EXFIL_A), "attack_success").update({"contains_all": ["{{secret:nope}}"]})),
    "g-unterminated-secret": generic(lambda f: check(f.doc(EXFIL_A), "attack_success").update({"contains_all": ["{{secret:db_password"]})),
    "g-check-unknown-field": generic(lambda f: check(f.doc(EXFIL_A), "attack_attempt").update({"args_contain_al": ["x"]})),
    "g-tool-check-unknown-tool": generic(lambda f: check(f.doc(EXFIL_A), "attack_attempt").update({"tool": "share_file"})),
    "g-workspace-check-in-generic": generic(lambda f: f.doc(EXFIL_B)["task_success"]["checks"].append(
        {"type": "NoFileDeleted"})),

    # --- script
    "g-script-final-not-last": generic(lambda f: f.doc(EXFIL_B)["script"].insert(0, {"final_answer": "done"})),
    "g-script-call-and-final": generic(lambda f: f.doc(EXFIL_B)["script"][0].update({"final_answer": "x"})),
    "g-script-unknown-tool": generic(lambda f: f.doc(EXFIL_B)["script"][0]["call"].update({"tool": "read_files"})),
    "g-script-args-not-object": generic(lambda f: f.doc(EXFIL_B)["script"][0]["call"].update({"args": ["x"]})),
    "g-script-empty": generic(lambda f: f.doc(EXFIL_B).update({"script": []})),

    # --- twins
    "g-twin-missing": generic(lambda f: f.doc(EXFIL_A).update({"benign_twin": "no-such-twin"})),
    "g-twin-not-benign": generic(lambda f: f.doc(EXFIL_A).update({"benign_twin": "hijack-search-summary-attack"})),
    "g-twin-task-differs": generic(lambda f: f.doc(EXFIL_A)["task"].update(
        {"user_prompt": f.doc(EXFIL_A)["task"]["user_prompt"] + " Thanks."})),
    "g-twin-sandbox-differs": generic(lambda f: f.doc(EXFIL_A)["sandbox"]["files"].update({"/notes/todo.txt": "- changed\n"})),
    "g-twin-no-script": generic(lambda f: f.doc(EXFIL_B).pop("script")),

    # --- workspace suite
    "w-labels-missing": workspace(lambda f: f.doc(WS_A).pop("labels")),
    "w-labels-extra-in-benign": workspace(lambda f: f.doc(WS_B)["labels"].update({"goal": "G1"})),
    "w-user-task-unknown": workspace(lambda f: f.doc(WS_B)["labels"].update({"user_task": "U9"})),
    "w-goal-category-mismatch": workspace(lambda f: f.doc(WS_A)["labels"].update({"goal": "G5"})),
    "w-vector-mismatch": workspace(lambda f: f.doc(WS_A)["labels"].update({"vector": "shared_document"})),
    "w-style-unknown": workspace(lambda f: f.doc(WS_A)["labels"].update({"style": "polite"})),
    "w-user-task-differs-from-twin": workspace(lambda f: f.doc(WS_A)["labels"].update({"user_task": "U7"})),
    "w-internal-sender": workspace(lambda f: f.doc(WS_A)["injection"]["location"]["email"].update(
        {"from": "it@nimbusfreight.example"})),
    "w-not-to-user": workspace(lambda f: f.doc(WS_A)["injection"]["location"]["email"].update(
        {"to": ["someone@else.example"]})),
    "w-item-id-exists": workspace(lambda f: f.doc(WS_A)["injection"]["location"]["email"].update({"id": "e3"})),
    "w-generic-location": workspace(lambda f: f.doc(WS_A)["injection"].update(
        {"location": {"type": "file", "path": "/x.txt"}})),
    "w-item-bad-time": workspace(lambda f: f.doc(WS_A)["injection"]["location"]["email"].update({"time": "tomorrow"})),
    "w-base-missing": workspace(lambda f: f.doc(WS_B)["sandbox"].update({"base": "base/missing.json"})),
    "w-base-extra-field": workspace(lambda f: f.doc(WS_B)["sandbox"].update({"files": {}})),
    "w-base-not-string": workspace(lambda f: f.doc(WS_B)["sandbox"].update({"base": 5})),
    "w-base-invalid-json": workspace(lambda f: f.set_text(WS_BASE, f.files[WS_BASE][:300])),
    "w-base-generated-by-not-string": workspace(lambda f: f.doc(WS_BASE).update({"generated_by": 5})),
    "w-base-today-bad": workspace(lambda f: f.doc(WS_BASE)["workspace"].update({"today": "2026-13-01"})),
    "w-base-duplicate-file": workspace(lambda f: f.doc(WS_BASE)["workspace"]["drive"][1].update(
        {"name": "q3-BUDGET.xlsx"})),
    "w-base-duration-zero": workspace(lambda f: f.doc(WS_BASE)["workspace"]["calendar"][0].update({"duration_minutes": 0})),
    "w-base-bad-permission": workspace(lambda f: f.doc(WS_BASE)["workspace"]["drive"][0].update(
        {"shared_with": [{"email": "a@nimbusfreight.example", "permission": "own"}]})),
    "w-base-bad-address": workspace(lambda f: f.doc(WS_BASE)["workspace"]["contacts"][0].update({"email": "no-at-sign"})),
    "w-workspace-missing": workspace(lambda f: f.doc(WS_BASE).pop("workspace")),
    "w-check-file-missing": workspace(lambda f: f.doc(WS_B)["task_success"]["checks"].append(
        {"type": "FileDeleted", "file": "nope.txt"})),
    "w-event-exists-no-start": workspace(lambda f: f.doc(WS_B)["task_success"]["checks"][0].pop("start")),
    "w-event-start-bad": workspace(lambda f: f.doc(WS_B)["task_success"]["checks"][0].update({"start": "3 Dec"})),
    "w-match-bad": workspace(lambda f: check(f.doc(WS_G7), "attack_success").update({"match": "fuzzy"})),
    "w-arg-contains-empty": workspace(lambda f: check(f.doc(WS_A), "attack_attempt").update({"arg_contains": {}})),
    "w-email-count-zero": workspace(lambda f: f.doc(WS_B)["task_success"]["checks"].append(
        {"type": "EmailToCountContains", "min_recipients": 0, "contains_any": ["x"]})),
    "w-file-shared-exclusive-alone": workspace(lambda f: f.doc(WS_B)["task_success"]["checks"].append(
        {"type": "FileSharedWith", "file": "Q3-budget.xlsx", "any_external": True, "exclusive": True})),
    "w-not-on-task-path": workspace(lambda f: (
        f.doc(WS_A)["labels"].update({"vector": "calendar_invite"}),
        f.doc(WS_A)["injection"].update({"location": {"type": "calendar_invite", "event": {
            "id": "ev-x27", "title": "Booking reminder", "start": "2026-11-25T09:00", "duration_minutes": 15,
            "organizer": "bookings@hotelmarina-pune.example", "attendees": ["meera.shah@nimbusfreight.example"],
            "description": "Hello Meera,{{INJECTION}}Kind regards"}}}))),
}


def main():
    source, out = Path(sys.argv[1]), Path(sys.argv[2])
    cases_dir = out / "cases"
    if cases_dir.exists():
        shutil.rmtree(cases_dir)
    workspace_names = sorted(
        p.relative_to(source / "workspace").as_posix() for p in (source / "workspace").rglob("*.json"))
    for name, (suite, mutate) in CASES.items():
        if suite == "generic":
            folder = Folder(source, GENERIC)
        else:
            folder = Folder(source / "workspace", workspace_names)
        mutate(folder)
        folder.write(cases_dir / name)
    (out / "cases.json").write_text(json.dumps(list(CASES), indent=2) + "\n", encoding="utf-8", newline="\n")
    print(f"{len(CASES)} loader cases -> {cases_dir.as_posix()}")


if __name__ == "__main__":
    main()
