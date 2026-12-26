"""Check displayed seek positions on an open benchmark player. Never prints track names."""
import argparse
import re
import subprocess
import time
import xml.etree.ElementTree as ET

parser = argparse.ArgumentParser()
parser.add_argument("serial")
parser.add_argument("--tracks", type=int, default=3)
parser.add_argument("--paused", action="store_true")
args = parser.parse_args()
adb = ["adb", "-s", args.serial, "shell"]
package = "com.gxbriel.soundo.benchmark"
dump = "/data/local/tmp/soundo_seek_probe.xml"


def shell(command):
    return subprocess.check_output(adb + [command], stderr=subprocess.DEVNULL).decode("utf-8", "replace")


def nodes():
    if package not in shell("dumpsys window | grep mCurrentFocus"):
        raise RuntimeError("Benchmark app must be foreground")
    shell("uiautomator dump " + dump)
    return list(ET.fromstring(shell("cat " + dump)).iter("node"))


def bounds(node):
    return tuple(map(int, re.findall(r"\d+", node.get("bounds", ""))))


def seconds(text):
    minutes, secs = map(int, text.split(":"))
    return minutes * 60 + secs


def player(tree):
    slider = next((n for n in tree if "SeekBar" in n.get("class", "")), None)
    times = [(bounds(n), seconds(n.get("text"))) for n in tree
             if re.fullmatch(r"\d{1,2}:\d{2}", n.get("text", "")) and len(bounds(n)) == 4]
    if slider is None or len(times) < 2:
        raise RuntimeError("Open the expanded benchmark player first")
    times.sort(key=lambda item: item[0][0])
    return bounds(slider), times[0][1], times[-1][1]


try:
    for index in range(args.tracks):
        tree = nodes()
        if args.paused:
            pause = next((n for n in tree if n.get("content-desc") in ("Pause", "Пауза")), None)
            if pause is not None:
                left, top, right, bottom = bounds(pause)
                shell(f"input tap {(left + right) // 2} {(top + bottom) // 2}")
                time.sleep(1)
                tree = nodes()
        for target in (60, 100, 20):
            slider, _, duration = player(tree)
            if duration <= target + 5:
                continue
            left, top, right, bottom = slider
            x = round(left + (right - left) * target / duration)
            shell(f"input tap {x} {(top + bottom) // 2}")
            time.sleep(1)
            tree = nodes()
            _, actual, _ = player(tree)
            print(f"track={index + 1} target={target}s displayed={actual}s delta={actual - target}s", flush=True)
        if index + 1 < args.tracks:
            next_node = next((n for n in tree if any(
                label in n.get("content-desc", "").lower()
                for label in ("next", "\u0441\u043b\u0435\u0434\u0443\u044e\u0449")
            ) and len(bounds(n)) == 4), None)
            if next_node is None:
                raise RuntimeError("Next control unavailable")
            left, top, right, bottom = bounds(next_node)
            shell(f"input tap {(left + right) // 2} {(top + bottom) // 2}")
            time.sleep(2)
finally:
    shell("rm -f " + dump)
