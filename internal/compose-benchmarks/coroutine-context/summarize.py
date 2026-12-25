"""Validate the paired measurements and produce CSVs. Negative changes mean savings."""
import csv
import json
import re
import sys
from collections import defaultdict
from pathlib import Path
from statistics import mean, median

FOCUS = {"changeString": (640, 0, 640), "changeRequest": (640, 0, 640)}
SCROLL = {"plainString": (23, 24, 23), "fastString": (140, 144, 140),
          "fadeRequest": (1051, 24, 23)}
VERSIONS = ("base", "context")


def read(path):
    with path.open() as file:
        return list(csv.DictReader(file))


def write(path, rows):
    with path.open("w", newline="") as file:
        writer = csv.DictWriter(file, rows[0].keys(), lineterminator="\n")
        writer.writeheader()
        writer.writerows(rows)


def change(before, after):
    return 100 * (after / before - 1)


def jmh(root, pixels):
    records = {}
    for entry in read(root / "order.csv"):
        mode, version, number = entry["mode"], entry["version"], int(entry["round"])
        tag = f"{number:02}-{mode}-{version}"
        result, = json.loads((root / (tag + ".json")).read_text())
        assert result["params"]["scenario"] == mode and result["forks"] == 1
        assert result["warmupIterations"] == 6 and result["measurementIterations"] == 8
        time = result["primaryMetric"]
        alloc = result["secondaryMetrics"]["gc.alloc.rate.norm"]
        assert time["scoreUnit"] == "us/op" and alloc["scoreUnit"] == "B/op"
        assert len(time["rawData"][0]) == len(alloc["rawData"][0]) == 8
        log = (root / (tag + ".log")).read_text()
        hashes, = re.findall(rf"PIXELS {mode} ([a-f0-9 ]+)", log)
        pixels[mode].add(tuple(hashes.split()))
        counts = re.findall(rf"COUNTERS {mode} ([0-9 ]+)", log)
        assert len(counts) == 14
        frames = 0
        for count in counts[-8:]:
            cycles, rows, draws, hits, slots, misses, factories = map(int, count.split())
            assert rows == hits == 640 * cycles and misses == 0 and factories == 1
            frames += 80 * cycles
        records[mode, number, version] = (time["score"], alloc["score"], frames)
    assert len(records) == 20
    for mode in FOCUS:
        for number in range(1, 6):
            (t0, b0, f0), (t1, b1, f1) = (records[mode, number, v] for v in VERSIONS)
            yield dict(suite="jmh", model=mode, round=number, base_us=t0, context_us=t1,
                       time_pct=change(t0, t1), base_bytes=b0, context_bytes=b1,
                       bytes_pct=change(b0, b1), frames=f0 + f1)


def blocks(root, modes, rounds, warm, measured, pixels):
    for number in range(1, rounds + 1):
        groups = defaultdict(dict)
        for version in VERSIONS:
            log = (root / f"{number:02}-{version}.log").read_text()
            for mode in modes:
                hashes, = re.findall(rf"PIXELS {mode} ([a-f0-9 ]+)", log)
                pixels[mode].add(tuple(hashes.split()))
                counts = re.findall(rf"COUNTERS {mode} ([0-9 ]+)", log)
                assert len(counts) == warm + measured
                assert all(tuple(map(int, c.split())) == (1, *modes[mode], 0, 0, 1)
                           for c in counts)
        rows = read(root / f"{number:02}.csv")
        assert len(rows) == len(modes) * 2 * (warm + measured)
        for row in rows:
            mode, version, block = row["mode"], row["version"], int(row["block"])
            assert int(row["round"]) == number and int(row["warm"]) == int(block <= warm)
            assert tuple(int(row[k]) for k in ["rows", "draws", "hits"]) == modes[mode]
            if block > warm:
                # Compare render-thread CPU time and JVM allocations in matched 80-frame blocks.
                groups[mode, block][version] = int(row["cpu"]) / 80000, int(row["bytes"]) / 80
        for mode in modes:
            pairs = [groups[mode, i] for i in range(warm + 1, warm + measured + 1)]
            def measure(index):
                before, after = [[p[v][index] for p in pairs] for v in VERSIONS]
                return median(before), median(after), median(map(change, before, after))
            t0, t1, dt = measure(0)
            b0, b1, db = measure(1)
            yield dict(suite=root.name, model=mode, round=number, base_us=t0, context_us=t1,
                       time_pct=dt, base_bytes=b0, context_bytes=b1, bytes_pct=db,
                       frames=2 * measured * 80)


def main(root):
    pixels = defaultdict(set)
    pairs = list(jmh(root / "jmh", pixels))
    pairs.extend(blocks(root / "focus", FOCUS, 8, 126, 90, pixels))
    pairs.extend(blocks(root / "scroll", SCROLL, 4, 30, 36, pixels))
    for hashes in pixels.values():
        signature, = hashes
        assert len(signature) == 4 and len(set(signature)) >= 3
    write(root / "pairs.csv", pairs)
    summary = []
    for suite, mode in dict.fromkeys((p["suite"], p["model"]) for p in pairs):
        rows = [p for p in pairs if p["suite"] == suite and p["model"] == mode]
        aggregate = mean if suite == "focus" else median
        result = dict(suite=suite, model=mode, rounds=len(rows),
                      faster=sum(row["time_pct"] < 0 for row in rows),
                      frames=sum(row["frames"] for row in rows))
        for key in ("base_us", "context_us", "time_pct", "base_bytes", "context_bytes", "bytes_pct"):
            result[key] = aggregate(row[key] for row in rows)
        summary.append(result)
        print(f"{suite:6} {mode:14} {result['time_pct']:+.2f}% time  "
              f"{result['bytes_pct']:+.2f}% bytes  {result['faster']}/{len(rows)} faster")
    write(root / "summary.csv", summary)


if __name__ == "__main__":
    main(Path(sys.argv[1]) if len(sys.argv) > 1 else Path(__file__).parent / "results")
