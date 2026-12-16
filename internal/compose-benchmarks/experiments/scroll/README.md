# Coil LazyColumn scroll benchmark

This bundle compares Coil at c4279ecc110ec90d48b26180780415aafded68d4 with the two helper annotation changes in optimization.patch. The benchmark module lives outside the checkout. The production patch lets the Compose compiler remember the lambdas built by transformOf and onStateOf.

## Test design

- The test device was a fresh Pixel 10 AOSP emulator running API 37 on ARM64 with four virtual CPU cores, 3 GB RAM, a 1080 × 2424 display at 420 dpi and 60 Hz, and host graphics on an Apple M3 Max.
- Both APKs were built as non-debuggable, minified R8 releases, signed with the local debug key and compiled on-device with the speed filter. They had separate package names so they could be alternated without reinstalling. Both used the same app source and Coil dependency versions.
- The plain case uses a keyed LazyColumn with 128 rows of 80 dp each. Each row has a 64 dp AsyncImage, a shared placeholder, success and error callbacks, and a text label. The offset case also reads firstVisibleItemIndex and firstVisibleItemScrollOffset in the item composition to fade the text near the top. The image inputs stay the same.
- Before each launch the app process is stopped. It preloads 128 distinct 192 × 192 solid-color bitmaps in Coil's memory cache and scrolls 50 steps down and 50 up to warm up. After a pause it takes 150 measured steps down and 150 back at 24 dp (63 px) per frame. Each measured scroll covers 45 rows each way. The runner checks all 300 positions. The scroll uses the LazyListState scroll API with a frame clock, so gesture recognition, fling physics, network and decode are outside the measurement.
- Six paired runs per scenario use alternating order. Trials 10, 12, 14 run plain then offset, original then fixed. Trials 11, 13, 15 reverse both orders. The initial validation passes are excluded.
- The frame listener runs on a separate thread. The app joins FrameMetrics.VSYNC_TIMESTAMP to the Compose frame timestamp, and saves results after scrolling. Times in the raw frame files are nanoseconds. The per-run summary uses milliseconds. UI time adds input handling, animation callbacks, layout/measure and draw. Total time comes directly from TOTAL_DURATION and includes GPU and scheduling time. It is a latency measurement. Consecutive frames can overlap. A deadline miss means total duration reached or exceeded that frame's Android DEADLINE. The emulator can assign different budgets to successive frames.
- Draws count executions of the drawWithContent modifier on the AsyncImage, including any necessary ones for newly visible rows. Rows counts executions of the item body. Hits and misses count request results. Draws are neither requests nor GPU draw calls. The dropped column counts missed FrameMetrics reports.
- The summary uses the median of the six run medians and the median of the six run P95s for each variant. Deadline misses are summed across runs. These are emulator measurements for this workload. They do not establish physical device performance.

## Reproduction

Run `python3 analyze.py` next to the included results directory to recalculate runs.csv from the saved frames and counters. The raw input files are grouped by trial number, scenario and version.

To repeat on a disposable test device, use a clean copy of the Coil commit above. Copy the included scrolltest module into it and append `include("scrolltest")` to settings.gradle.kts. Build with `./gradlew --offline --max-workers=4 :scrolltest:assembleRelease -PprobeVariant=original`. Save scrolltest/build/outputs/apk/release/scrolltest-release.apk as original.apk outside the build directory. Apply optimization.patch, build with `-PprobeVariant=fixed` in place of the original property, and save the result as fixed.apk. Both builds require the normal Coil toolchain and cached dependencies for offline mode.

Install each APK with `adb -s SERIAL install --no-incremental -r FILE.apk` and compile each package using `adb -s SERIAL shell cmd package compile -m speed -f coil3.scrollbench.VERSION`, replacing VERSION with original or fixed. The supplied run.py targets a disposable emulator named Scroll37 on emulator-5564 and checks its name. Set those two values to match the intended test device. Use a fresh results directory for a new run. The runner stops only the benchmark packages on launch. The measured path assumes a 420 dpi display.

## Frame matching and retries

The runner requires at least 295 of 300 scroll steps to have a corresponding Android frame timing. Timing percentiles and deadline counts use only matched frames. Draws, scroll positions and cache hits cover the entire scroll. Pair 4 in the plain scenario initially produced 287 matches for the first build tested, so the runner stopped. The benchmark resumed by repeating the pair under the same threshold. The excluded directory preserves the original incomplete attempt for inspection. The resume script uses a fresh Android trial ID for each attempt to keep old logs separate and maps accepted results back to the original pair numbering in the filenames.
