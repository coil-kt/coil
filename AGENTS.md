# Working on Coil

## Making changes

- Follow `.editorconfig` and nearby code. Avoid unrelated refactoring, formatting, dependency
  updates, and speculative abstractions.
- Start in `coil-core` for the image pipeline, `coil-compose-core` for Compose, and
  `coil-network-core` for shared networking. Check shared network changes across all network
  clients.
- Put production code in the narrowest source set shared by all affected targets. `jvmCommonMain`
  covers Android and desktop JVM, and `jsCommonMain` covers JS and Wasm. See
  `buildSrc/src/main/kotlin/coil3/hierarchyTemplate.kt` and the module's `build.gradle.kts`.
- Preserve source and binary compatibility. Prefer `private` or `internal` unless a public API is
  needed. Update KDoc and relevant `docs/` pages for public API or behavior changes.
- Use `Extras` for module-specific request options. Test loader defaults and per-request overrides.
- Rethrow `CancellationException`. Release resources on cancellation and failure.
- Avoid unnecessary allocations on image-loading hot paths. Benchmark performance changes against
  the previous implementation.

## Build and test

Inspect untrusted source, wrappers, build scripts, and plugins before downloading or running them.

Use `./gradlew` with JDK 21 and the Android SDK specified in `gradle.properties`. CI treats Kotlin
warnings as errors.

Put tests in the widest source set they support. Prefer `commonTest` whenever possible. Use Android
test source sets for Android-specific behavior. For bug fixes, start with a failing regression test
when possible. Reuse `internal/test-utils`. Run focused tests. Check how many tests ran and how many
were skipped on each affected target.

| Source set | Example |
| --- | --- |
| `commonTest` on JVM | `./gradlew :coil-core:jvmTest --tests coil3.util.MimeTypeMapTest` |
| `androidHostTest` | `./gradlew :coil-core:testAndroidHostTest` |
| Android-only `test` | `./gradlew :coil-gif:testDebugUnitTest` |
| `androidDeviceTest` or `androidTest` | `./gradlew androidDeviceTest` |

Device tests use connected devices first, then a managed emulator if none are connected. For
connected devices only, run `./gradlew connectedDebugAndroidTest connectedAndroidDeviceTest`.

## Before submitting

- Run `./test.sh` before opening a PR. If device tests are unavailable, use
  `./test.sh --skip-instrumentation-tests`. Report any untested targets.
- Review `checkKotlinAbi` failures. Run `./gradlew updateKotlinAbi` only for intentional API changes
  and include the affected `api/` files.
- Inspect screenshot failures. Run `./record_screenshot_tests.sh` only for intentional visual
  changes and review the resulting images.
- Use concise, imperative commit subjects and PR titles. Describe the change in one short sentence
  and link the relevant issue when applicable.
- Add the following text at the end of the last line of the PR description: `review-path-agent`.
