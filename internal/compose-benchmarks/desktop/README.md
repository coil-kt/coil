# Coil PR #3722 on Compose for desktop

This compares both commits in [PR #3722](https://github.com/coil-kt/coil/pull/3722)
against their merge base. The run measured 1,239,040 frames in 22 fresh JVM pairs
on an Apple M3 Max with JDK 21, Compose Multiplatform 1.13.0 and Skiko 0.156.1.

Open [report.html](report.html) locally for the interactive results. See
[summary.csv](summary.csv) for confidence intervals and [pairs.csv](pairs.csv)
for the individual JVM pairs. The Compose scenarios live in
[Workload.kt](desktopbench/src/jvmMain/kotlin/bench/Workload.kt).

## Results

Each row compares mean time per frame including pauses. The table shows geometric
means across JVMs. Negative changes indicate lower costs. Allocation covers
the JVM heap on the rendering thread. Frames render offscreen with a warm image
cache, excluding presentation, network access and decoding.

| Scenario | Base µs | PR µs | Mean change | 95% interval | p95 change | Allocation change |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Plain scrolling | 279.1 | 281.0 | +0.68% | -0.17% to +1.54% | +0.29% | -0.33% |
| Fading labels | 352.6 | 305.6 | -13.33% | -14.77% to -11.87% | -11.24% | -11.69% |
| Fast scrolling with fading labels | 426.4 | 390.2 | -8.49% | -9.57% to -7.38% | -8.24% | -6.72% |
| No placeholder or callback | 303.5 | 303.4 | -0.05% | -1.05% to +0.97% | -0.46% | -0.10% |
| Placeholder only | 351.9 | 305.8 | -13.10% | -14.14% to -12.05% | -11.03% | -11.08% |
| Callback only | 354.5 | 307.4 | -13.31% | -13.97% to -12.64% | -11.33% | -11.07% |
| rememberAsyncImagePainter | 308.8 | 309.4 | +0.19% | -0.62% to +1.00% | -0.40% | -1.67% |
| SubcomposeAsyncImage | 332.8 | 332.6 | -0.06% | -0.94% to +0.83% | -0.48% | -0.57% |
| Animated grid | 1237.7 | 1081.4 | -12.63% | -13.14% to -12.12% | -13.64% | -34.01% |
| Grid with 12 swaps per frame | 1273.7 | 1149.5 | -9.75% | -10.56% to -8.93% | -10.68% | -21.13% |
| Draw-only grid control | 959.4 | 958.3 | -0.12% | -0.32% to +0.09% | -0.67% | +0.70% |

The list variants after plain scrolling read scroll position during row composition
to fade the text. With both a placeholder and a callback, the image draw modifier
ran 1,000 times per 80 frames on the baseline and 24 times with the PR. Plain
scrolling recorded 24 draws on both builds.

The benchmark starts from the desktop suite in coil-kt/coil at
fb9b14d2c50a80312f98e26267f98352826f0fdf, with updated workloads, timing,
scheduling, analysis and report. See the Coil repository for the Apache 2.0 license.

## Rebuild the report

Run `python3 -B summarize.py` from this directory with Python 3.10
or later. This reads the raw JVM logs and 22 CSVs. It verifies counts, timing
bounds, frame signatures, block order, pair completeness and equal work.
The resulting summary.csv and pairs.csv contain full-precision values. No
third-party Python packages are required. For an independent arithmetic check,
run `python3 -B check.py`. It also generates a temporary validate.html that
exercises the report controls when opened in a browser.

* In the runner and logs "main" denotes c4279ecc110ec90d48b26180780415aafded68d4,
  the merge base. "changed" denotes 7afddc1e39337308dfdc88b45d5140bfa43a9065,
  the PR with both commits. All eight files changed by the PR matched that head.
* matched/roundN.csv contains per-cycle totals including warmup. Each go command
  covers 80 frames. Divide elapsed_ns and cpu_ns by 80,000 for microseconds per
  frame. Divide thread_bytes by 80 for bytes per frame. Discard warm=1 for analysis.
* matched/roundN-{main,changed}.log contains validation signatures and all 80
  individual frame times in nanoseconds after each COUNTERS line, in CSV order
  for the respective build. The sum of these readings excludes small loop and
  clock overheads captured by the outer cycle timer. The .gc files cover the
  entire process including startup, validation and warmup.
* Typical wall time uses the median of the 32 cycle averages per process.
  Mean wall time, CPU and bytes include every measured cycle. Percentiles use
  individual frames within each process. The summary combines each metric
  across processes using a geometric mean, with the relative change and a
  paired t interval in log space. Columns ending in pct, lo or hi use percent,
  ratio uses PR divided by base, and wins counts strict decreases. Cycle
  counts are per 80 frames. In summary.csv, over_5ms counts individual frames
  over 5 ms in the entire measured set for that build and workload.
* "paired" uses the median of 32 within-cycle ratios for each JVM pair.
  "late" uses just the second half. "main_first" and "changed_first" split
  cycles by order. The absolute typical times are medians computed separately
  per build before taking the ratio, so these cross-checks can differ slightly.
* builds.sha256 lists the 53 JARs of each build in runtime order. Only the
  coil-compose and coil-compose-core JARs differed in this run.

## Collect new data

Use a fresh scratch directory so the runner cannot resume the supplied results.
The commands below assume macOS, JDK 21, a full local Coil checkout with the base
commit, the Android SDK and the Gradle dependencies already cached. Review
the build and benchmark sources before running. Run the commands below from this directory.

```sh
set -eu
work=$(mktemp -d)
cp -R desktopbench build.sh stage.py combined.patch Matched.java matched.py summarize.py template.html "$work/"
mkdir "$work/src"
git -C "$(git rev-parse --show-toplevel)" archive c4279ecc110ec90d48b26180780415aafded68d4 | tar -xf - -C "$work/src"
cd "$work"
bash build.sh
javac -proc:none -cp 'main/*' -d classes Matched.java
shasum -a 256 main/*.jar changed/*.jar > builds.sha256
caffeinate -i python3 -B matched.py
python3 -B summarize.py
```

This runs a pair of separate JVMs in each round. Benchmark order uses a
counterbalanced schedule with a seeded shuffle. Each workload occupies each
position twice, and each ordered pair of distinct workloads occurs twice in
adjacent positions. A new run will have different timings.
