"""Summarize complete pairs. Each input is the samples.jsonl of one runner."""
import json
import math
import statistics as stats
import sys
from collections import defaultdict
from pathlib import Path


def metrics(sample):
    overrun = sorted((total - deadline) / 1e6 for total, deadline in sample["frames"])
    return {
        "P95 overrun (ms)": overrun[math.ceil(.95 * len(overrun)) - 1],
        "Missed deadlines (%)": 100 * sum(t > 0 for t in overrun) / len(overrun),
        "Creation (ms)": sample["creationNs"] / 1e6,
        "Settled PSS (MiB)": sample["finalPssKb"] / 1024,
        "Peak sampled RSS (MiB)": sample["peakRssKb"] / 1024,
    }


def summarize(samples):
    groups = defaultdict(dict)
    for sample in samples:
        key = sample["runner"], sample["pair"], sample["ui"], sample["side"], sample["profile"]
        trial = sample["trial"]
        if trial in groups[key]:
            raise ValueError(f"Duplicate trial {key} {trial}")
        groups[key][trial] = metrics(sample)
    if not groups:
        raise ValueError("No samples")
    pairs = sorted({k[:2] for k in groups})
    rows = defaultdict(list)
    for pair in pairs:
        for ui in ("views", "compose"):
            values = {}
            for side in ("base", "candidate"):
                modes = {}
                for profile in ("on", "off"):
                    group = groups[pair + (ui, side, profile)]
                    if set(group) != {0, 1, 2}:
                        raise ValueError(f"Incomplete group: {pair} {ui} {side} {profile}")
                    modes[profile] = {
                        name: stats.median(m[name] for m in group.values()) for name in group[0]
                    }
                values[side] = modes["on"].copy()
                for name in ("Creation (ms)", "P95 overrun (ms)"):
                    values[side]["Profile saving in " + name] = modes["off"][name] - modes["on"][name]
            for name, base in values["base"].items():
                rows[ui, name].append((base, values["candidate"][name]))
    return rows


def report(rows):
    print("Each pair compares medians of three fresh processes per side. "
          "Profile saving = control minus profiled. Differences use the metric's units "
          "(percentage points for missed deadlines).\n")
    print("|UI|Metric|Pairs|Base median|Candidate median|Median Δ|Median absolute Δ|SD of Δ|Max absolute Δ|")
    print("|---|---|---:|---:|---:|---:|---:|---:|---:|")
    for (ui, name), values in rows.items():
        a, b = zip(*values)
        d = [y - x for x, y in values]
        print(f"|{ui}|{name}|{len(d)}|{stats.median(a):.3f}|{stats.median(b):.3f}|"
              f"{stats.median(d):+.3f}|{stats.median(map(abs, d)):.3f}|"
              f"{stats.stdev(d):.3f}|{max(map(abs, d)):.3f}|")


if __name__ == "__main__":
    report(summarize(json.loads(line) for path in sys.argv[1:] for line in Path(path).read_text().splitlines()))
