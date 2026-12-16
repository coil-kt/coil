# Android Compose restart and skip benchmark

The starting point is Coil c4279ecc110ec90d48b26180780415aafded68d4 plus fix.patch. That patch is the first AsyncImage optimization in this series. All comparisons already include that fix. Each experimental source change is in reports/<variant>/variant.patch relative to that starting point.

## Method

A disposable 60 Hz Pixel 10 AOSP API 37 ARM64 emulator used 4 virtual cores, 3 GB RAM, host graphics on Apple M3 Max, 1080 × 2424 pixels and 420 dpi. The benchmark used Kotlin 2.5.0 and Compose Multiplatform 1.13.0, R8-minified non-debuggable release APKs with separate application IDs, the local debug signing key and full on-device compilation using the speed filter. No network or disk loads were measured.

Each trial cold-launches an activity, prepares a 32 MiB memory cache with 128 separate colored 192 × 192 bitmaps, and mounts a keyed LazyColumn of 80 dp rows, 64 dp images and labels. The benchmark scrolls 24 dp per vsync for 40 warm-up steps, then 60 measured steps down and 60 up. It covers 18 rows in each direction. All 120 scroll positions are verified. There are four runs per comparison with the order reversed between passes and rotated halfway through. The script requires at least 118 of 120 exact timestamp matches. Attempts below this threshold are saved separately. Timings describe this emulator and workload, not physical-device performance. The earlier 300-step test had different instrumentation, so compare within this experiment.

## Workloads

| ID | Work performed |
|---|---|
| plain | Ordinary AsyncImage with an explicit loader. No scroll offset read by rows. |
| offset | AsyncImage in rows reading the scroll offset to fade the label. Same request object. |
| single | Same as offset through the singleton overload. |
| subplain | Ordinary SubcomposeAsyncImage with a success slot. |
| sub | Rows reading the offset with a success slot defined inline that captures a counter. |
| painter | Rows reading the offset with rememberAsyncImagePainter and Image. |
| factory | Offset workload with an additional scroll state read at the root to exercise setSingletonImageLoaderFactory every frame. The explicit loader handles the requests. This deliberately exaggerates the frequency of setup. |
| stable | Separate follow-up using a single prebuilt success slot across recompositions. |
| rebuilt | Separate follow-up creating an equivalent ImageRequest for each row invocation. The call timer starts after request construction. |

## Variants

| ID | Difference from current |
|---|---|
| current | Starting point above. |
| helpers | Remove NonRestartableComposable from transformOf and onStateOf. |
| all | Remove all 17 uses from both public library modules. |
| inner | Add it to the two private AsyncImage and SubcomposeAsyncImage implementations. |
| core | Remove it from the four public Unit-returning core overloads, leaving the singleton overloads unchanged. |
| content | Add it to SubcomposeAsyncImageContent. |
| factory | Add it to setSingletonImageLoaderFactory. |
| slotplain | Replace Stable on contentOf with Composable. |
| values | Compiler audit only. Remove all nine uses on functions returning a value and add it to the private painter and three size resolver functions. |
| slots | Compiler audit only. Same as slotplain with NonRestartableComposable added. |
| clean | Release DEX comparison after removing nine redundant annotations from functions returning values. |
| before, after, outer | Second harness using the starting point, clean plus composable contentOf, and all respectively. Only compare within the same workload. |

## Metrics

Files in results contain raw nanosecond values and text counters. The frame listener runs on a separate thread. Frames are joined to the Compose frame clock using VSYNC_TIMESTAMP. UI time sums Android input, animation, layout/measure and draw durations. Total time is FrameMetrics.TOTAL_DURATION including GPU and scheduling. Frames can overlap, so total duration is latency and cannot be inverted to compute FPS. A late frame is one at or beyond the Android-assigned deadline for that frame.

The call timer surrounds the image composable call inside the item content. It includes the benchmark branch and clock overhead. It excludes later layout, subcomposition and draw work. The factory timer separately surrounds the setter in the root composable. Tiny call timings can fluctuate substantially. The control APKs current and helpers have identical DEX bytes. Their spread shows why a small timing advantage alone is insufficient evidence for an optimization.

Rows count item body executions. Slots count success slot body executions. Draws count image draw modifier calls. Hits and misses count cache results. Summary times and counts use medians across four runs, except matched frames, missed deadlines, dropped reports and cache misses which are summed. Call microseconds are per-run averages aggregated by median. See runs.csv for each trial.

## Reproduction

Run python3 analyze.py beside the results directory to recreate runs.csv and summary.csv. The report includes the compiler metrics, normalized javap output and variant patches. Normalization of javap output omits constant-pool indexes and source information strings. Run python3 compare.py after building current, helpers and clean to compare classes.dex from the three APKs. The raw hashes for current and helpers match. All three match after omitting the checksum, signature and R8 map identifier. See dex.json.

For a new build use a clean export of the specified Coil commit in a src directory next to these scripts. Apply fix.patch in that directory. Copy the included scrolltest directory into src and append `include("scrolltest")` to src/settings.gradle.kts. Copy src/coil-compose-core/src/commonMain to core and src/coil-compose/src/commonMain to singleton alongside the scripts. The scripts overwrite files in that temporary source copy. Use an empty results directory.

Build with `bash build.sh current helpers all inner slotplain content factory core` and then run `python3 run.py` on a disposable emulator. For the follow-up, run `bash build.sh clean`, `python3 extra.py`, `bash build.sh before after outer`, then `python3 additional.py`. The runners target emulator-5564 and check the AVD name Restart37. Adjust both for the intended emulator. Use a 420 dpi display. Only the benchmark packages are installed and stopped by these scripts. Offline builds require the normal cached Coil toolchain.


## Changes kept

kept.patch is the final tracked diff against the base commit, including the initial helper fix. The nine value-returning annotation removals and the factory setter addition were checked independently. We retained all eight public image wrapper annotations. The change to contentOf was an experiment and was dropped. AsyncImageRecompositionTest.kt is the accompanying regression test for the initial fix. factorytest/FactoryProbeTest.kt is a separate temporary JVM probe of lazy initialization across recompositions with the coil-compose dependency added.
