# Coroutine context reuse in AsyncImage

This isolates the [ForwardingCoroutineContext change](../../../coil-compose-core/src/commonMain/kotlin/coil3/compose/internal/ForwardingCoroutineContext.kt)
in [Coil #3722](https://github.com/coil-kt/coil/pull/3722). When adding or removing
an element returns the same delegate, Coil can return the same wrapper. That lets
[`withContext`](https://github.com/Kotlin/kotlinx.coroutines/blob/1.10.2/kotlinx-coroutines-core/common/src/Builders.common.kt#L140-L165)
take its identity fast path.

## Results

With eight cached images changing every frame, context reuse reduced median
paired frame time by **1.62% for URLs** and **2.83% for ImageRequest objects**.
It saved about **896 bytes per frame** (112 bytes per image) in both cases.
There was no consistent improvement in LazyColumn scroll time.

| JMH workload | Baseline µs/frame | Reuse µs/frame | Time change | JVM bytes change | Faster pairs |
| --- | ---: | ---: | ---: | ---: | ---: |
| URL strings | 32.90 | 32.13 | −1.62% | −3.22% | 5/5 |
| Prebuilt ImageRequest objects | 32.35 | 31.70 | −2.83% | −3.22% | 5/5 |

The two time columns show the median score for each build. The percentages
are medians of the within-round changes, so dividing those columns can give a
different value. Negative percentages mean less time or fewer bytes.

[Workload.kt](desktopbench/src/jvmMain/kotlin/bench/Workload.kt) calls
`AsyncImage(model, null)` in an offscreen Compose scene. Eight images overlap
in an 8 × 8 pixel area to minimize raster cost. Each frame alternates between two
sets of memory-cached 192 × 192 bitmaps. This measures replacing models, including
composition and drawing. It excludes display presentation, decoding and network I/O.

[Frames.java](Frames.java) runs 80 frames per invocation and reports time per
frame. The [20 JMH forks](results/jmh) cover five rounds per input type and build,
with one benchmark thread, six 400 ms warmups, eight 400 ms measurements and
the GC profiler. The two builds each occupied every position once in the
original five-build run. All 2,034,160 measured frames for this pair are included.

## Interleaved checks

[Matched.java](Matched.java) measures CPU time and heap allocation on the rendering
thread. Each JVM runs one 80-frame block at a time, with the order varied between
blocks. For each round we take the median percentage change across paired blocks.

| Scene | CPU time change | Allocated bytes change | Faster rounds |
| --- | ---: | ---: | ---: |
| Eight URL changes per frame | −2.61% | −3.73% | 8/8 |
| Eight ImageRequest changes per frame | −2.28% | −2.87% | 8/8 |
| LazyColumn, 24 px per frame | +0.40% | −0.33% | 1/4 |
| LazyColumn, 144 px per frame | −0.12% | −0.62% | 2/4 |
| LazyColumn, fading labels | +0.07% | −0.09% | 2/4 |

The [focused runs](results/focus) use 126 warmup and 90 measured blocks per round
and report the mean across eight rounds. The [scrolling runs](results/scroll)
use 30 warmup and 36 measured blocks and report the median across four rounds.
The 412 × 924 lists scroll down for 40 frames and back up for 40 frames.
The regular and fast lists load 23 and 140 images per block. The fading list
uses prebuilt requests and recomposes rows as label opacity changes.

## Repeat with just the two builds

Running the scripts below with only the baseline and optimized builds gave
similar JMH results. The median paired changes were −2.46% for URLs (4/5 pairs)
and −1.18% for prebuilt requests (5/5 pairs). Both allocated 3.22% fewer bytes.
The timing differences are small and vary between JVMs.

See the [repeat summary](results/repeat/summary.csv) and [individual pairs](results/repeat/pairs.csv)
for all seven comparisons. The raw files and tables above describe the original
experiment. The repeat is reported separately.

## Verify the recorded results

Run from `internal/compose-benchmarks/coroutine-context` with Python 3.10+.

```sh
python3 summarize.py
```

This checks the sampled frame hashes, cache hits, workload counts and complete
pairs, then regenerates [pairs.csv](results/pairs.csv) and
[summary.csv](results/summary.csv). Time is elapsed time for JMH and rendering
thread CPU time for the interleaved checks. Both CSVs use microseconds and bytes
per frame. The raw block CSVs use nanoseconds and bytes per 80 frames.
Heap measurements exclude native allocations.

## Run the comparison

The original machine was an Apple M3 Max with OpenJDK 21.0.13.1, a 512 MiB G1
heap, JMH 1.37, Compose Desktop 1.13.0, Skiko 0.156.1 and coroutines 1.10.2.
Use a full Git checkout, JDK 21, the Android SDK for Coil's Gradle configuration,
Python 3.10+, Bash, curl, tar and shasum on macOS.

```sh
bash build.sh
# Use the directory printed by build.sh.
python3 run.py build/run.XXXXXXXX
```

[build.sh](build.sh) exports the squashed PR at `bd1f5befc` to a fresh build
directory. For the baseline it restores just ForwardingCoroutineContext.kt from
the parent. It checks the JMH dependency hashes and verifies that only the
coil-compose-core jar differs. The [baseline](results/base.sha256) and
[optimized](results/context.sha256) jar hashes from the original run are included.
Both sets matched when rebuilt from the squashed PR.

[run.py](run.py) replays just these two builds in their recorded relative order.
The original experiments also ran other variants between them. The gaps in
the position numbers reflect those omitted variants. The runner writes new
measurements under the fresh build directory and leaves the recorded results
untouched. Use an idle machine for timing comparisons.
