# Coil ReadOnlyComposable benchmark

The baseline is c4279ecc110ec90d48b26180780415aafded68d4 with baseline.patch applied. It includes the earlier lambda and NonRestartableComposable changes. The public API and compiler settings were the same for every scroll build.

## What changed

* current is the starting point. control is a second build of the same code.
* removed omits all three ReadOnlyComposable annotations. The factory retains NonRestartableComposable.
* helpers adds ReadOnlyComposable to transformOf and onStateOf for compiler inspection only. Both generated methods call updateRememberedValue, so the annotation would promise more than they deliver. This build was never installed.
* early keeps the three annotations and uses a guard clause in previewHandler. The previous code started and ended a replace group on either path. The new code executes no replace group in the helper. See reports/early/variant.patch.

Each reports folder includes the variant patch, Compose compiler reports and javap disassembly with constant pool indexes and source metadata normalized. compare.py prints the SHA-256 digest of classes.dex after excluding the DEX checksum, signature and R8 mapping identifier (all occurrences of the ID). hashes.json contains the raw DEX hashes from the scroll builds. The normalized hashes of current, control, removed and helpers match.

## Scrolling

An AOSP Pixel 10 API 37 ARM64 emulator with host graphics, four virtual cores, 3 GiB RAM, 420 dpi and a 1080 × 2424 display at 60 Hz ran R8-minified, non-debuggable release builds compiled using the speed filter. Each trial launches a fresh activity, prepares 128 thumbnails in a 32 MiB memory cache and scrolls a keyed LazyColumn with 80 dp rows. After 40 warm-up steps the list moves 24 dp every frame for 60 frames down and 60 back. The benchmark checks positions and cache hits. It excludes touch, network and decoding.

Plain rows display AsyncImage with an explicit loader. Offset rows additionally read scroll state to fade a label. Painter rows do the same with rememberAsyncImagePainter and Image. Factory mode also forces the root to recompose to measure the singleton factory setter. We ran four trials per case and variant, changing the order. Each valid trial has at least 118 matching FrameMetrics VSYNC time stamps. Unmatched frames are excluded. Any excluded attempts are named exclude-*.

UI time sums input, animation, layout and draw. Total is Android FrameMetrics.TOTAL_DURATION and can include overlapping work on different frames. Late counts frames with total duration at least DEADLINE. Draws count thumbnail draw modifier invocations. Call times include clock overhead and synchronous composable work. The summary reports medians across trials except for matched frames, dropped reports, late frames and cache misses, which are summed.

## Direct measurement

Micro.kt contains both versions of the preview lookup, compiled in one release APK. Each frame times 2,000 calls of each version and checks the result against a supplied handler in inspection mode or null in normal mode. Each run warms up 50 frames before 120 timed frames. Four runs per mode balance which version ran first. Compare in pairs. Times include loop and identity-check overhead. These numbers apply to this synthetic experiment on the emulator.

## Reproduction

Use a disposable directory and a clean export of Coil at the baseline commit in a subdirectory called src. Run git apply ../baseline.patch there. Copy scrolltest into src and append include("scrolltest") to src/settings.gradle.kts on its own line. Keep utils.kt and singletonImageLoaders.kt next to the scripts. variants.py writes only to this temporary copy and reports. Start an empty matching emulator named ReadOnly37 on emulator-5564. Change the serial and name checks in both Python runners when necessary. The builds require Coil's offline Gradle cache, the Android SDK and a local debug signing key.

From this folder use bash build.sh current removed helpers early control, then python3 compare.py, python3 run.py and python3 analyze.py. Use an empty results directory for new runs. Run bash micro.sh last as it replaces the activity in the temporary copy. Run python3 report.py with an output directory argument for the final summary.
