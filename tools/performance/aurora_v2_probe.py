"""Benchmark-only Aurora experiments. Run from repo root with an explicit ADB serial.
Install the same benchmark APK before running. Only the isolated package is stopped.
Process allocation/CPU counters include receiver overhead. No GPU execution time is inferred.
"""
import json
import re
import subprocess
import sys
import time
from pathlib import Path

SERIAL = sys.argv[1]
PACKAGE = "com.gxbriel.soundo.benchmark"
PREFIX = PACKAGE + ".extra."
OUT = Path("benchmark/build/perf-v2/aurora")
OUT.mkdir(parents=True, exist_ok=True)
MODES = {
    "current": "",
    "30fps": "--ei " + PREFIX + "AURORA_FPS 30",
    "offscreen50": "--ei " + PREFIX + "AURORA_SCALE_PERCENT 50",
    "offscreen25": "--ei " + PREFIX + "AURORA_SCALE_PERCENT 25",
    "offscreen12": "--ei " + PREFIX + "AURORA_SCALE_PERCENT 12",
    "hold": "--ez " + PREFIX + "AURORA_HOLD true",
}

def shell(command):
    return subprocess.check_output(["adb", "-s", SERIAL, "shell", command],
                                   text=True, encoding="utf-8", errors="replace")

def action(name):
    result = shell(f"am broadcast --receiver-foreground -n {PACKAGE}/com.gxbriel.soundo.benchmark.BenchmarkPlayerReceiver -a {PACKAGE}.action.{name}")
    if "result=1" not in result:
        raise RuntimeError(result)
    return result

def number(pattern, text):
    match = re.search(pattern, text)
    return int(match.group(1)) if match else None

results = []
try:
    action("CLEAR_PLAYER_FIXTURE")
    for iteration in range(5):
        names = list(MODES)
        if iteration % 2:
            names.reverse()
        for name in names:
            shell(f"am force-stop {PACKAGE}")
            shell(f"am start -W -n {PACKAGE}/com.gxbriel.soundo.MainActivity {MODES[name]}")
            time.sleep(2)
            shell(f"dumpsys gfxinfo {PACKAGE} reset")
            action("BEGIN_LIBRARY_ALLOCATION_WINDOW")
            try:
                time.sleep(3)
            finally:
                counters = action("END_LIBRARY_ALLOCATION_WINDOW")
            gfx = shell(f"dumpsys gfxinfo {PACKAGE} framestats")
            mem = shell(f"dumpsys meminfo {PACKAGE}")
            (OUT / f"{name}-{iteration}.txt").write_text(gfx + "\n" + mem, encoding="utf-8")
            results.append({
                "mode": name, "iteration": iteration,
                "frames": number(r"Total frames rendered:\s*(\d+)", gfx),
                "janky": number(r"Janky frames:\s*(\d+)", gfx),
                "pss_kb": number(r"TOTAL PSS:\s*(\d+)", mem),
                "gl_mtrack_kb": number(r"GL mtrack\s+(\d+)", mem),
                **{k: number(k + r"=(\d+)", counters) for k in ("wallMs", "cpuMs", "allocatedBytes", "gcCount")},
            })
            (OUT / "results.json").write_text(json.dumps(results, indent=2), encoding="utf-8")
        print("completed", iteration + 1, flush=True)
finally:
    shell(f"am force-stop {PACKAGE}")
