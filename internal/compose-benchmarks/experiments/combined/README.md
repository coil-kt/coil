# Coil LazyColumn against main

The main branch was verified against GitHub at 40c817f986ac1c95868d0b11caa0145ead67a5cd on December 16, 2026. The combined build applies combined.patch to that revision. This contains all five changed library files in the checkout. The two JVM regression tests and their test-only dependency are outside the runtime graph. The only difference between the checkout's base c4279ecc110ec90d48b26180780415aafded68d4 and main is Roborazzi, a screenshot test plugin. For offline availability setup.py selects the locally cached 1.81.0 plugin for both builds instead of 1.82.0. Runtime dependencies are identical. Both apps use the same source under scrolltest. hashes.json records the release DEX digests.

## What each trial measures

The test device is a temporary Pixel 10 AOSP emulator, API 37, ARM64, four virtual CPU cores, 3 GiB RAM, 1080 × 2424 at 420 dpi and 60 Hz, with host graphics on an Apple M3 Max. This is an emulator comparison. Results on a phone may differ. Both applications are R8-minified non-debuggable releases signed locally with the debug key and compiled with the Android speed filter. They have separate package names so we can alternate them without reinstalling. There is no timer around individual composable calls.

Each trial force-stops and launches its app, builds a 32 MiB cache and preloads 128 distinct 192 × 192 bitmaps. The UI sets the singleton image loader factory above a keyed LazyColumn of 128 rows, each 80 dp high with a 64 dp thumbnail and text. Models are stable ImageRequest instances with a memory cache key and no explicit image size. Each trial warms up for 100 steps and waits for the list to settle. It then scrolls 24 dp per display tick for 150 steps down and 150 steps back, covering 45 rows each way. The test validates each position, successful memory cache usage and exactly one initialization of the singleton. A fixed pace measures how much work each frame takes. It excludes touch handling, flings, network and decoding.

* plain uses AsyncImage, a shared placeholder and stable success and error callbacks. The row body is independent of scroll position.
* offset uses the same image inputs. Each row reads the index and pixel offset of the first visible row to fade the label near the top. This makes rows recompose often while the image stays unchanged.
* painter is the offset workload with Image and rememberAsyncImagePainter.
* sub is the offset workload with SubcomposeAsyncImage and an inline success slot that calls SubcomposeAsyncImageContent.

There are six paired trials of each AsyncImage case and four pairs each for painter and sub. The starting build alternates within each workload, and the workload order reverses on even passes. The raw files use trial group numbers 10 through 15 for passes 1 through 6. Each pair uses one shared launch ID recorded in the text logs. If a run matches fewer than 295 of 300 frames the pair is excluded and repeated, with excluded attempts saved separately.

## Metrics

Android's Window frame listener runs on a separate thread. We join VSYNC_TIMESTAMP to the exact timestamp supplied by Compose. Frame files store nanoseconds. Unmatched frames are omitted from frame timings. Each run covers the full planned scroll. Draws count invocations of the thumbnail drawWithContent modifier. A draw is neither a request nor a GPU draw call. Rows count item body executions. Hits count successful cache loads during scrolling. Setups count calls to the setter during the measured interval. Factories count factory invocations across the whole launch.

UI is the sum of the input handling, animation, layout/measure and draw phase durations. It is a wall-time measure of those phases. Total comes from TOTAL_DURATION, which includes scheduling and GPU work and can overlap between frames. The emulator's deadline can vary across frames. For example, a duration over 16.7 ms can still meet a 33.3 ms deadline. A miss is total duration at least DEADLINE. The separate long-interval count measures gaps over 25 ms between successive Compose frame times. The first-to-last time spans 299 intervals for 300 steps.

The main tables show medians across run medians and across run P95s. Draws, slots, hits and rows are also per-run medians. Deadline misses, missed reports, long intervals, setter calls and matched frames are summed. Percentages compare the combined summary to the corresponding main summary. paired.csv separately reports changes within each pair. Its pair numbers refer to global passes. Small changes are sensitive to host load and emulator variance. The paired trial is the repeat unit. Individual frames in a run are correlated.

## Reproduction

To analyze saved observations use python3 analyze.py and then python3 report.py OUTPUT_DIR. runs.csv is one row per run, paired.csv one row per comparison and summary.csv one row per workload and build. The report is standalone and has no network dependencies.

To repeat on Android, use a new empty directory containing the scripts, combined.patch and scrolltest. Export the specified main commit into a subdirectory named src using git archive. Run bash build.sh from the scripts directory. It modifies only the disposable source copy. Offline builds require the cached toolchain and dependencies, Android SDK and a local debug signing key. Start an empty emulator with matching device parameters named Combined37 at emulator-5564, or change the runner's two checks for your disposable device. Run python3 -B run.py with a fresh results directory and capture its output as run.log, then analyze as above.
