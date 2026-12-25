"""Paired fallback probe for the isolated benchmark package on 1080x2408 devices.

Run from the repository root with SERIAL BASELINE_APK CANDIDATE_APK.
Raw dumps remain under benchmark/build. Draw-to-swap is a proxy, not CPU frame
duration. The deadline delta is from gfxinfo, not Macrobenchmark FrameTimingMetric.
"""
import json
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path

SERIAL, BASELINE, CANDIDATE = sys.argv[1:4]
RESUME = int(sys.argv[4]) if len(sys.argv) > 4 else 0
PACKAGE = "com.gxbriel.soundo.benchmark"
OUT = Path(os.environ.get("SOUNDO_UI_PROBE_OUTPUT", "benchmark/build/perf-v2/paired"))
OUT.mkdir(parents=True, exist_ok=True)
XML = "/sdcard/soundo_ui_v2_probe.xml"

def adb(*args):
    return subprocess.check_output(["adb", "-s", SERIAL, *args], text=True,
                                   encoding="utf-8", errors="replace").strip()

def shell(command):
    return adb("shell", command)

def action(name):
    for attempt in range(4):
        result = shell(f"am broadcast --receiver-foreground -n {PACKAGE}/com.gxbriel.soundo.benchmark.BenchmarkPlayerReceiver -a {PACKAGE}.action.{name}")
        if "result=1" in result:
            return result
        # Some GSI builds briefly freeze the package after replacement.
        if 'data=' in result or attempt == 3:
            raise RuntimeError(result)
        time.sleep(2)

def tap(x, y):
    shell(f"input tap {x} {y}")

def find(label, mini=False):
    for _ in range(6):
        try:
            shell(f"uiautomator dump {XML}")
            tree = ET.fromstring(shell(f"cat {XML}"))
        except (subprocess.CalledProcessError, ET.ParseError):
            time.sleep(1)
            continue
        for node in tree.iter("node"):
            if label not in (node.get("text"), node.get("content-desc")):
                continue
            x, y, right, bottom = map(int, re.findall(r"\d+", node.get("bounds", "")))
            if mini and y < 1750:
                continue
            return (x + right) // 2, (y + bottom) // 2
        time.sleep(1)
    raise RuntimeError("UI state missing: " + label)

def percentile(values, p):
    if not values:
        return None
    values.sort()
    return round(values[round((len(values) - 1) * p)], 2)

def measure(phase, iteration, scenario, work):
    shell(f"dumpsys gfxinfo {PACKAGE} reset")
    action("BEGIN_LIBRARY_ALLOCATION_WINDOW")
    start = time.monotonic()
    try:
        work()
    finally:
        counters = action("END_LIBRARY_ALLOCATION_WINDOW")
    elapsed = round((time.monotonic() - start) * 1000)
    raw = shell(f"dumpsys gfxinfo {PACKAGE} framestats")
    mem = shell(f"dumpsys meminfo {PACKAGE}")
    folder = OUT / phase
    folder.mkdir(exist_ok=True)
    (folder / f"{scenario}-{iteration}.txt").write_text(raw + "\n" + mem, encoding="utf-8")
    rows = []
    for block in raw.split("---PROFILEDATA---")[1::2]:
        lines = block.strip().splitlines()
        if not lines:
            continue
        header = lines[0].split(",")
        for line in lines[1:]:
            try:
                row = dict(zip(header, map(int, line.strip().strip(",").split(","))))
                if row["Flags"] == 0 and row["FrameCompleted"] > row["IntendedVsync"]:
                    rows.append(row)
            except (ValueError, KeyError):
                pass
    draw = [(r["SwapBuffers"] - r["DrawStart"]) / 1e6 for r in rows
            if 0 < r["SwapBuffers"] - r["DrawStart"] < 1e9]
    deadline = [(r["FrameCompleted"] - r["FrameDeadline"]) / 1e6 for r in rows
                if 0 < r["FrameDeadline"] < 2**62]
    def number(pattern, text):
        match = re.search(pattern, text)
        return int(match.group(1)) if match else None
    return {
        "phase": phase, "iteration": iteration, "scenario": scenario,
        "frames": len(rows), "elapsed_ms": elapsed,
        "draw_to_swap_ms": [percentile(draw, p) for p in (.5, .95, .99)],
        "deadline_delta_ms": [percentile(deadline, p) for p in (.5, .95, .99)],
        "miss_fraction": round(sum(v > 0 for v in deadline) / len(deadline), 3) if deadline else None,
        "pss_kb": number(r"TOTAL PSS:\s*(\d+)", mem),
        "gl_mtrack_kb": number(r"GL mtrack\s+(\d+)", mem),
        **{k: number(k + r"=(\d+)", counters)
           for k in ("wallMs", "cpuMs", "allocatedBytes", "gcCount")},
    }

def scroll():
    for direction in (0, 0, 1, 1):
        shell("input swipe " + ("540 1800 540 700 250" if direction == 0 else "540 700 540 1800 250"))
        time.sleep(.5)

results = []
if RESUME:
    results = [r for r in json.loads((OUT / "results.json").read_text(encoding="utf-8"))
               if r["iteration"] < RESUME]
try:
    for iteration in range(RESUME, 5):
        phases = [("baseline", BASELINE), ("candidate", CANDIDATE)]
        if iteration % 2:
            phases.reverse()
        for phase, apk in phases:
            adb("install", "-r", apk)
            time.sleep(5)
            action("CLEAR_PLAYER_FIXTURE")
            action("PREPARE_LIBRARY_FIXTURE")
            shell(f"am force-stop {PACKAGE}")
            shell(f"am start -W -n {PACKAGE}/com.gxbriel.soundo.MainActivity")
            time.sleep(2)
            find("Библиотека")
            results.append(measure(phase, iteration, "home_idle", lambda: time.sleep(3)))
            def tabs():
                tap(780, 2100); time.sleep(1)
                tap(300, 2100); time.sleep(1)
            results.append(measure(phase, iteration, "tabs", tabs))
            find("Библиотека")
            tap(780, 2100)
            find("Библиотека")
            results.append(measure(phase, iteration, "library_scroll", scroll))
            tap(300, 2100)
            time.sleep(1)
            action("START_PLAYER_FIXTURE")
            x, y = find("SounDo benchmark fixture", mini=True)
            results.append(measure(phase, iteration, "player_open", lambda: (tap(x, y), time.sleep(1.2))))
            x, y = find("Свернуть плеер")
            results.append(measure(phase, iteration, "player_close", lambda: (tap(x, y), time.sleep(1.2))))
            find("SounDo benchmark fixture", mini=True)
            action("CLEAR_PLAYER_FIXTURE")
            action("CLEAR_LIBRARY_FIXTURE")
            (OUT / "results.json").write_text(json.dumps(results, indent=2), encoding="utf-8")
        print("completed", iteration + 1, flush=True)
finally:
    try:
        action("CLEAR_PLAYER_FIXTURE")
    finally:
        try:
            action("CLEAR_LIBRARY_FIXTURE")
        finally:
            shell(f"rm -f {XML}")
