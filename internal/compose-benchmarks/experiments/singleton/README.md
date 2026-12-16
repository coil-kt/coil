# Singleton factory setter on Android

## Comparison

The two Coil builds differ only in the import and annotation of setSingletonImageLoaderFactory. Both keep ReadOnlyComposable. "Before" omits NonRestartableComposable. "After" includes it. The code comes from c4279ecc110ec90d48b26180780415aafded68d4 plus annotated.patch for the current Compose library edits. See reports/before/variant.patch for the exact A/B difference.

The Compose compiler lists the original setter as restartable and skippable. The annotated version calls SingletonImageLoader.setSafe on each execution of the parent body. This is distinct from executing the supplied factory. See the compiler reports and normalized javap output under reports. In the expanded R8 builds the setter was optimized into wu.D. The extracted instructions in optimized.txt shrink from 105 to 54 16-bit code units. Both contain an adapter construction (lm0) for the supplied Kotlin function. The restartable version can skip that step. The annotated version reaches the construction on each parent execution. DEX instructions alone cannot establish how many heap allocations survive ART optimization. See mapping-excerpt.txt for the relevant R8 names. inspect.sh extracts these instructions using the local SDK for this build only, since R8 may rename symbols between builds.

The sample assertions check lazy initialization and the number of loader creations across recompositions.

## Device and runs

A dedicated Pixel 10 AOSP API 37 ARM64 emulator used host graphics on an Apple M3 Max, four virtual cores, 3 GiB of RAM, a 1080 × 2424 display, 420 dpi and 60 Hz. Kotlin 2.5.0, Compose Multiplatform 1.13.0 and the project compiler settings were used. We installed R8-minified, non-debuggable, locally signed release builds with different application IDs and fully compiled both with the speed filter. These are emulator timings. Each run force-stops and launches its own app. Paired comparisons alternate which app launches first. Each expanded workload runs six pairs. The replay uses the original four pairs.

Every scroll uses a keyed LazyColumn, a 32 MiB memory cache with 128 preloaded bitmaps, 80 dp rows, 64 dp thumbnails and labels. The list scrolls 24 dp per frame. After 40 warm-up steps it moves 18 rows down and back over 120 measured frames. We check the position at every step, all cache results and the number of calls to the setter. Network, decoding and touch input are excluded.

## Workloads

* plain uses singleton AsyncImage without a scroll offset read at the root. After initial composition the setter is never called during this scroll.
* ready reads the scroll offset at the root to force recomposition, reuses the same factory reference and uses the singleton loader for the images. It is initialized by the time measurement starts.
* change is the same as ready with two distinct prebuilt factories alternating on successive frames. The 63 px step changes offset parity, including across a 210 px row boundary.
* lazy forces root recomposition while giving AsyncImage its loader explicitly. The singleton is left uninitialized. This corresponds to the earlier experiment, with extra counters and a separate per-call timer log.
* batch calls the real composable 1,000 times per frame with the singleton initialized. Each frame separately times one stable and one alternating block. Block order reverses for trials 2, 3 and 6. This synthetic case amortizes timer overhead and keeps code hot. It has 40 warm-up frames and 120 measured frames. It measures repeated call throughput, not a typical UI.
* replay uses a byte-identical MainActivity.kt from the earlier Compose annotation benchmark. Its factory mode forces root recomposition and an explicit loader leaves the singleton uninitialized. It records the sum of elapsed times, without the expanded harness's per-call data. Both libraries include subsequent edits from the worktree.

## Reading the data

First call is timed on the initial composition of each fresh app process, before the first singleton lookup. It includes cold class and method costs, excludes image loading and is not app startup time. Setter times for repeated composition are the median of each run's arithmetic mean in microseconds, including timing overhead. The expanded harness also records each call, the latency of adjacent clock reads, median and P95. We do not subtract the clock cost. The batch figures are medians of the per-run median batch costs divided by 1,000. Ratios divide the before median by the after median. Each paired win is one trial where the after value is lower. Use the absolute savings and consistency across trials to interpret ratios.

UI time adds Android FrameMetrics input, animation, layout and draw. Total uses TOTAL_DURATION and may include overlapping work on different frames. A late frame has total duration at least DEADLINE. Only exact matches to the frame clock are used for frame statistics. Each run must have at least 118 of 120 matches. The call counters and timers cover the entire 120-step interval, independently of matched frames. Summary times are medians of run-level statistics. Matched frames, late frames, dropped reports and cache misses are summed.

## Reproduction

Use an empty temporary folder for each series. Place a clean git archive of the baseline commit in a subdirectory named src. Apply annotated.patch in src, copy the series' scrolltest directory into src, and append include("scrolltest") on its own line to src/settings.gradle.kts. Keep the supplied setter.kt beside the Python files. The scripts modify this disposable copy. The project toolchain and dependencies must be cached locally for offline builds.

Start a matching temporary Factory37 emulator at emulator-5564. Both runners explicitly check that name and serial. From the series directory run bash build.sh before after, python3 run.py and python3 analyze.py, using an empty results directory. Finish one series before installing the other. For the replay use the replay/ scripts and activity. To analyze existing results, run python3 analyze.py from each directory then python3 report.py OUTPUT_DIR from the top directory.
