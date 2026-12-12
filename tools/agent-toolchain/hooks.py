"""Advisory Codex hook. No network, tool payloads, prompts, device or merge.
Run --self-test for pure tests; --summary for local category counts.
"""
import collections
import json
import pathlib
import subprocess
import sys
import tempfile
import unittest

LIMIT = 256 * 1024
CATEGORIES = {"session", "edit", "shell", "mcp", "subagent", "other"}

def category(event, tool):
    if event == "SessionStart":
        return "session"
    if tool in ("apply_patch", "Edit", "Write"):
        return "edit"
    if tool in ("Bash", "exec_command"):
        return "shell"
    if tool.startswith("mcp__"):
        return "mcp"
    if tool in ("spawn_agent", "Agent"):
        return "subagent"
    return "other"

def git(*args):
    return subprocess.run(["git", *args], capture_output=True, text=True, timeout=5)

def log_path():
    result = git("rev-parse", "--git-path", "soundo-agent-events.jsonl")
    if result.returncode:
        return None
    return pathlib.Path(result.stdout.strip())

def record(path, kind):
    if kind not in CATEGORIES:
        return
    if path.exists() and path.stat().st_size >= LIMIT:
        return
    with path.open("a", encoding="utf-8") as file:
        file.write(json.dumps({"category": kind}) + "\n")

def summary(path):
    counts = collections.Counter()
    if path and path.is_file():
        with path.open(encoding="utf-8") as file:
            for line in file:
                try:
                    kind = json.loads(line).get("category")
                    if kind in CATEGORIES:
                        counts[kind] += 1
                except (ValueError, AttributeError):
                    continue
    return dict(counts)

def hook(payload):
    event = payload.get("hook_event_name", "")
    if event not in ("SessionStart", "PostToolUse"):
        return {}
    tool = payload.get("tool_name", "")
    kind = category(event, tool if isinstance(tool, str) else "")
    try:
        path = log_path()
        if path:
            record(path, kind)
    except (OSError, subprocess.SubprocessError):
        pass
    if event == "SessionStart":
        return {"hookSpecificOutput": {"hookEventName": "SessionStart", "additionalContext": "SounDo: read AGENTS.md §§4.2, 6.3, 6.4 and docs/agents/RELEASE_FIRST.md. Prioritize existing release blockers and actual completion; large library stress tests deferred. Use scoped checks, do not claim unrun tests."}}
    if kind == "edit":
        try:
            if git("diff", "--check").returncode or git("diff", "--cached", "--check").returncode:
                return {"systemMessage": "SounDo: git diff --check reported an issue. Inspect locally and fix only your changes before integration."}
        except (OSError, subprocess.SubprocessError):
            return {"systemMessage": "SounDo: local diff check unavailable; run it before PR."}
    return {}

class Tests(unittest.TestCase):
    def test_categories(self):
        for event, tool, expected in [("SessionStart", "", "session"), ("PostToolUse", "apply_patch", "edit"), ("PostToolUse", "Bash", "shell"), ("PostToolUse", "mcp__private__tool", "mcp"), ("PostToolUse", "spawn_agent", "subagent"), ("PostToolUse", "unknown", "other")]:
            self.assertEqual(category(event, tool), expected)
    def test_log(self):
        with tempfile.TemporaryDirectory() as folder:
            p = pathlib.Path(folder) / "events.jsonl"
            record(p, "mcp")
            record(p, "mcp")
            record(p, "secret_not_a_category")
            self.assertEqual(summary(p), {"mcp": 2})
            self.assertNotIn("secret", p.read_text())
    def test_unrelated_event(self):
        self.assertEqual(hook({"hook_event_name": "Stop"}), {})

if __name__ == "__main__":
    if "--self-test" in sys.argv:
        unittest.main(argv=[sys.argv[0]])
    elif "--summary" in sys.argv:
        print(json.dumps(summary(log_path()), sort_keys=True))
    else:
        try:
            payload = json.load(sys.stdin)
            print(json.dumps(hook(payload if isinstance(payload, dict) else {})))
        except (ValueError, OSError, subprocess.SubprocessError):
            print("{}")
