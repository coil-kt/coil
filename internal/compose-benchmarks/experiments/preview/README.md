# Checking Coil's previewHandler on Android

The source baseline is c4279ecc110ec90d48b26180780415aafded68d4 plus early.patch from the worktree. lookup.patch shows the complete A/B difference. Both variants keep ReadOnlyComposable. We added the same benchmark-only PreviewProbe.kt in the temporary coil-compose-core Android source set for both builds so the timing loop calls the real internal function. The workspace code contains no benchmark instrumentation.

## Direct benchmark

A headless AOSP Pixel 10 API 37 ARM64 emulator with 4 virtual cores, 3 GiB RAM, host graphics on Apple M3 Max, 1080 × 2424 pixels at 420 dpi and 60 Hz ran both R8-minified non-debuggable release apps. Both apps were compiled with the speed filter. The two builds use different application IDs. Kotlin 2.5.0 and Compose Multiplatform 1.13.0 used the project's normal compiler settings with compiler reports enabled.

The activity runs one timed block per mode each frame. Each block calls previewHandler 2,000 times and checks that the result is either null or exactly the supplied handler. A separate untimed composition alternates inspection mode on each frame and switches handler identity on successive preview frames. The app verifies the observed identity on every transition. The CSV files record how many transitions were checked including initial frames. Every trial warms up 50 frames, then measures 120. The order of APKs alternates over six matched trials. The first block is inspection mode in trials 2, 3 and 6. Divide the block duration by 2,000 to get the per-call time including loop and identity-check overhead. The summary uses the median across frames for each run, then the median across the six runs per variant. These hot loop timings do not estimate total app speed.

## Scrolling

MainActivity times a keyed LazyColumn with 80 dp rows, 64 dp thumbnails, a 32 MiB memory cache and 128 preloaded bitmaps. Each run warms up 40 frames and measures 60 steps down and 60 back at 24 dp per frame. Plain is ordinary AsyncImage. Painter is rememberAsyncImagePainter with rows that read the offset to change label alpha. Results cover four matched pairs per workload. The runner checks all 120 positions and cache misses. We match FrameMetrics timestamps to the Compose frame clock, require at least 118 matches per run, and exclude unmatched frames from frame statistics. UI sums input, animation, layout and draw. Total is FrameMetrics.TOTAL_DURATION. Late counts frames with a total duration at least DEADLINE. Frame times are medians of run medians. Missed deadlines are summed. Tests exclude network access, decoding and touch input.

## Evidence and reproduction

The reports directories include normalized javap disassembly, Compose compiler reports, method extracts from optimized classes.dex and an R8 mapping excerpt. lookup-javap.txt shows one startReplaceGroup and endReplaceGroup pair per branch in the original implementation. lookup-dex.txt shows the actual optimized Android code, with obfuscated names. The early return removes group handling from both paths.

For a new run start from a clean git archive of the baseline commit in an empty src subdirectory. Apply early.patch in src. Copy scrolltest into src and append include("scrolltest") on its own line to src/settings.gradle.kts. Copy PreviewProbe.kt to src/coil-compose-core/src/androidMain/kotlin/coil3/compose/internal/. From the directory containing the scripts, run bash build.sh original early. The scripts replace only the temporary copy of utils.kt with original.kt or early.kt. An offline project toolchain and local debug signing key are required.

Use an otherwise idle disposable emulator named Preview37 on emulator-5564 or adapt both checks in run.py. Run python3 run.py with an empty results folder. Use python3 extract.py to extract release code from the APKs with the original R8 mappings available. Analyze the included measurements with python3 analyze.py. Use python3 report.py OUTPUT_DIRECTORY to write the report and archive.
