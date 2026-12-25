"""Replay the baseline and context builds in their recorded relative order."""
import csv
import os
import shutil
import subprocess
import sys
from contextlib import ExitStack
from pathlib import Path

HERE = Path(__file__).resolve().parent
RECORDED = HERE / "results"
JAVA = ["java", "-Djava.awt.headless=true", "-Xms512m", "-Xmx512m", "-XX:+UseG1GC"]


def classpath(build, *folders):
    jars = [jar for folder in folders for jar in sorted((build / folder).glob("*.jar"))]
    return os.pathsep.join(map(str, [build / "classes", *jars]))


def run_jmh(build, out):
    out.mkdir()
    shutil.copyfile(RECORDED / "jmh/order.csv", out / "order.csv")
    with (out / "order.csv").open() as order:
        for row in csv.DictReader(order):
            mode, version = row["mode"], row["version"]
            name = f"{int(row['round']):02}-{mode}-{version}"
            print(name, flush=True)
            cmd = [
                *JAVA, "-cp", classpath(build, "jmh", version),
                "org.openjdk.jmh.Main", "bench.Frames.frame", "-t", "1", "-foe", "true",
                "-prof", "gc", "-tu", "us", "-f", "1", "-wi", "6", "-w", "400ms",
                "-i", "8", "-r", "400ms", "-p", "scenario=" + mode,
                "-rf", "json", "-rff", str(out / (name + ".json")),
            ]
            with (out / (name + ".log")).open("w") as log:
                subprocess.run(cmd, stdout=log, stderr=subprocess.STDOUT, check=True)


def send(worker, command):
    process, log = worker
    if command:
        print(command, file=process.stdin, flush=True)
    counters = []
    for line in process.stdout:
        log.write(line)
        if line.startswith("COUNTERS "):
            counters = line.split()[1:]
        if line.startswith("OK "):
            return line.split()[1:], counters
    raise RuntimeError(f"Worker stopped during {command!r}. See {log.name}")


def run_blocks(build, out):
    out.mkdir()
    for source in sorted((RECORDED / out.name).glob("??.csv")):
        print(out.name, source.stem, flush=True)
        with ExitStack() as stack:
            rows = csv.DictReader(stack.enter_context(source.open()))
            output = stack.enter_context((out / source.name).open("w", newline=""))
            writer = csv.DictWriter(output, rows.fieldnames, lineterminator="\n")
            writer.writeheader()
            workers = {}
            for version in ("base", "context"):
                log = stack.enter_context((out / f"{source.stem}-{version}.log").open("w"))
                cmd = [*JAVA, "-cp", classpath(build, version), "bench.Matched"]
                process = stack.enter_context(subprocess.Popen(
                    cmd, stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=log, text=True,
                ))
                workers[version] = process, log
                send(workers[version], None)

            # Advance only one JVM at a time. Keep just the schedule from the old CSV.
            mode = None
            for row in rows:
                if mode != row["mode"]:
                    for worker in workers.values():
                        if mode:
                            send(worker, "close")
                        send(worker, "open " + row["mode"])
                    mode = row["mode"]
                times, counters = send(workers[row["version"]], "go")
                case, count, bodies, draws, hits, slots, misses, factories = counters
                assert case == mode and count == factories == "1" and misses == "0"
                row["wall"], row["cpu"], row["bytes"], row["checksum"] = times
                row.update(rows=bodies, draws=draws, hits=hits, slots=slots)
                writer.writerow(row)
            for worker in workers.values():
                send(worker, "close")
                print("exit", file=worker[0].stdin, flush=True)
                if worker[0].wait(timeout=15):
                    raise RuntimeError(f"Worker failed. See {worker[1].name}")


if __name__ == "__main__":
    build = Path(sys.argv[1]).resolve(strict=True)
    results = build / "results"
    results.mkdir()
    run_jmh(build, results / "jmh")
    run_blocks(build, results / "focus")
    run_blocks(build, results / "scroll")
    subprocess.run([sys.executable, str(HERE / "summarize.py"), str(results)], check=True)
