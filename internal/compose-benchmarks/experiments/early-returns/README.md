# Coil Compose early returns

The baseline is c4279ecc110ec90d48b26180780415aafded68d4 plus baseline.patch (the earlier Compose changes in this checkout). Both versions of the preview helper in this comparison already have the early return. reports/requests/variant.patch is the change to the two request functions. reports/both/variant.patch includes the slot change as well. The isolated slot change is in slot.patch.

## Compiler audit

Reports include patches, compiler metrics and javap output with source metadata and constant pool indexes normalized. Run python3 groups.py baseline guards shared flat requests both to see group calls in bytecode order. A plus begins a replace group, a minus ends one. Follow a single branch to count the groups executed. The DEX extracts for the two request functions come from the optimized release APKs.

* baseline is the starting point.
* guards tests nested request guards, callback guards and an early exit after Box in SubcomposeAsyncImage. The transform and callback functions still execute one group per call and the box paths still execute one per branch.
* shared tests sharing a resolver, an early return in rememberSizeResolver, callback guards and labeled slot returns. Guarding rememberSizeResolver adds a group where previously it only used remember. Sharing a resolver also changes how it is retained across model types.
* flat tests a separate early check for a supplied resolver, plus independent slot checks. The last form can execute as many as three groups even for the empty state.
* requests keeps a separate resolver for each model type and only changes requestOf and requestOfWithSizeResolver. Baseline to requests removes one group for both requestOf paths. The sized helper goes from three groups to one for explicit size, three to two for an implicit size on an existing request and stays at two for raw data.
* both also returns immediately after custom slot content, keeping the exhaustive state switch. This removes the final draw decision and its Compose group. The no-slot overload path is unchanged.

## Measurements

These are custom System.nanoTime measurements on an AOSP Pixel 10 API 37 ARM64 emulator, 60 Hz, 1080 × 2424 at 420 dpi, four virtual cores, 3 GiB RAM and host graphics on Apple M3 Max. Coil used Kotlin 2.5.0 and Compose Multiplatform 1.13.0. The R8-minified, non-debuggable release builds were installed with different application IDs and fully compiled with the speed filter. Timing is sensitive to the host and the emulator. The comparisons indicate direction, with limited precision.

The added temporary Android source RequestProbe.kt calls the actual internal Coil functions. Each 120-frame run follows 50 warm-up frames and times five blocks of 500 calls per frame. The order of the blocks rotates and which APK runs first alternates over six pairs. Every call checks that a stable model returns the same remembered object across frames. A separate untimed check switches between raw data, an implicit-size ImageRequest and an explicit-size ImageRequest, and alternates Crop and None. It verifies the returned model, resolver and the retention of a separate remember slot after the calls. The activity records the number of checks. Each block is timed as a unit. Values include loop and result-check overhead. The helper measurements describe warm recomposition with the same inputs.

The separate success-slot test runs both implementations in the same APK and alternates block order. It uses a real, memory-cached SubcomposeAsyncImage and a minimal success slot. The slot benchmark appends a renamed copy of the modified contentOf to the original source in a disposable build. Each block invokes the content lambda 200 times and checks the expected number of calls. Six paired trials have 50 warm-up and 120 measured frames each. For both tests each trial uses the median of per-frame block duration divided by calls per block. The report uses the median across trials, plus how often the modified version was faster.

The scrolling test has four pairs per workload. It compares baseline to requests for AsyncImage and rememberAsyncImagePainter, and requests to both for SubcomposeAsyncImage. Each activity uses a 32 MiB memory cache, 128 preloaded thumbnails, 80 dp keyed rows, 64 dp images and labels. It scrolls 24 dp per frame, warms up for 40 frames then scrolls down for 60 frames and back for 60. The painter and slot rows read the scroll offset. Each step and cache result is checked. Android FrameMetrics must match the frame timestamp exactly. We matched 2,878 of 2,880 frames. Two painter runs with the change matched 119 frames each, with slightly fewer row compositions. Total duration includes GPU and scheduling. UI time sums input, animation, layout and draw. Late counts frames with total duration at least DEADLINE. Counts of late frames are summed across runs. Neither networking nor decoding is timed.

## Reproduction

Use python3 analyze.py to regenerate the CSV summaries from results. Run python3 report.py OUTPUT_DIR to recreate the report and archive.

For new runs use a disposable directory. Place a clean export of the baseline commit in src, apply baseline.patch there and append include("scrolltest") to src/settings.gradle.kts on its own line. Copy scrolltest into src and RequestProbe.kt into src/coil-compose-core/src/androidMain/kotlin/coil3/compose/internal/. Keep the supplied utils.kt and SubcomposeAsyncImage.kt alongside the scripts. Use an empty results directory. The scripts overwrite sources only in this temporary copy. Builds need the project's cached Gradle toolchain and SDK.

Run TASK=:coil-compose-core:compileAndroidMain bash build.sh guards shared flat for compiler comparisons. Use bash build.sh baseline requests both for release builds. Run python3 run.py on an otherwise idle disposable emulator named Guards37 at emulator-5564. Adjust both checks when necessary. Use python3 extract.py for DEX evidence. Run bash slot.sh last as it replaces the temporary activity and appends the slot test to the temporary source.
