"""Summarize complete pairs. Each input is the samples.jsonl of one runner."""
import json
import math
import statistics as stats
import sys
from collections import defaultdict
from pathlib import Path

UIS = ("views", "compose")
SIDES = ("base", "candidate")
PROFILES = ("on", "off")
TRIALS = 6


def p95(values):
    return sorted(values)[math.ceil(.95 * len(values)) - 1]


def loader_metrics(samples):
    # Construction precedes UI selection. Pool the 12 cold launches and symmetrically
    # trim two at each end to limit the influence of brief scheduler stalls.
    def trimmed(key):
        times = sorted(s[key] for s in samples)
        return stats.mean(times[2:-2]) / 1e6

    return {
        "Creation (ms)": trimmed("creationNs"),
        "Creation thread CPU (ms)": trimmed("creationCpuNs"),
    }


def ui_metrics(samples):
    # A single launch may have very few frames in the slower deadline regime.
    # Compute the tail across every measured frame, including all deadline misses.
    overruns = [(t - d) / 1e6 for s in samples for t, d in s["frames"]]
    ui = [t / 1e6 for s in samples for t in s["uiNs"]]
    return {
        "P95 overrun (ms)": p95(overruns),
        "Missed deadlines (%)": 100 * sum(t > 0 for t in overruns) / len(overruns),
        "P95 UI phases (ms)": p95(ui),
        "Settled PSS (MiB)": stats.mean(s["finalPssKb"] for s in samples) / 1024,
        "PSS growth (MiB)": stats.mean(s["finalPssKb"] - s["initialPssKb"] for s in samples) / 1024,
        "Peak sampled RSS (MiB)": stats.mean(s["peakRssKb"] for s in samples) / 1024,
    }


def summarize(samples):
    groups = defaultdict(dict)
    for sample in samples:
        runner, pair = sample["runner"], sample["pair"]
        key = sample["side"], sample["profile"], sample["ui"], sample["trial"]
        group = groups[runner, pair]
        if key in group:
            raise ValueError(f"Duplicate trial {runner} {pair} {key}")
        group[key] = sample
    expected = {(s, p, u, t) for s in SIDES for p in PROFILES for u in UIS for t in range(TRIALS)}
    if not groups:
        raise ValueError("No samples")
    rows = defaultdict(list)
    for pair, group in sorted(groups.items()):
        if group.keys() != expected:
            raise ValueError(f"Unexpected or missing trials: {pair} {expected ^ group.keys()}")
        for ui in ("shared", *UIS):
            values = {}
            for side in SIDES:
                modes = {}
                for profile in PROFILES:
                    runs = [v for (s, p, u, _), v in group.items()
                            if s == side and p == profile and (u == ui or ui == "shared")]
                    modes[profile] = loader_metrics(runs) if ui == "shared" else ui_metrics(runs)
                values[side] = modes["on"].copy()
                for name in modes["on"]:
                    if ui == "shared" or name.startswith("P95"):
                        values[side]["Profile saving in " + name] = modes["off"][name] - modes["on"][name]
            for name, base in values["base"].items():
                rows[ui, name].append((base, values["candidate"][name]))
    return rows


def report(rows):
    print("Each pair uses six launches per UI, profile and revision. Creation pools both UIs. "
          "Profile saving = control minus profiled. Differences use the metric's units "
          "(percentage points for missed deadlines).\n")
    print("|UI|Metric|Pairs|Base median|Candidate median|Median Δ|Median absolute Δ|SD of Δ|Max absolute Δ|")
    print("|---|---|---:|---:|---:|---:|---:|---:|---:|")
    for (ui, name), values in rows.items():
        a, b = zip(*values)
        d = [y - x for x, y in values]
        sd = f"{stats.stdev(d):.3f}" if len(d) > 1 else "—"
        print(f"|{ui}|{name}|{len(d)}|{stats.median(a):.3f}|{stats.median(b):.3f}|"
              f"{stats.median(d):+.3f}|{stats.median(map(abs, d)):.3f}|"
              f"{sd}|{max(map(abs, d)):.3f}|")


if __name__ == "__main__":
    report(summarize(json.loads(line) for path in sys.argv[1:] for line in Path(path).read_text().splitlines()))
