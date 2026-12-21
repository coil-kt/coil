# Android benchmark comparisons

The Android benchmarks workflow compares the pull request merge commit with its base.
Manual runs compare the selected commit with itself on three GitHub-hosted runners.
Both sides of a same-commit comparison use copies of the same APKs. This measures
run-to-run noise, excluding rebuild variability. Results are informational.

Each runner uses one disposable API 34 emulator. Four paired rounds alternate which
revision goes first and balance profile order. Each installation starts three fresh
processes per UI. Both grids use the same local JPEGs with distinct cache keys,
a 6 MiB memory cache and 120 position-checked scroll steps down and back.

- Creation measures the first ImageLoader builder through build(), excluding the first request.
- Scrolling uses Window FrameMetrics within the motion interval. P95 is the nearest rank of
  total duration minus frame deadline. The missed fraction counts positive overruns.
  A scroll step need not produce a distinct window frame. Inspect frame counts and motionNs
  in the raw data. Reject runs with fewer than 60 frames or 40 distinct loaded items.
- Memory is whole-process PSS after settling and the largest RSS sample taken at 100 ms
  intervals during motion. The latter can miss brief spikes.
- Profile savings compare APKs with and without Coil's two baseline profile files.
  Both retain dependency rules. The runner verifies equal DEX hashes, different packaged
  profiles, successful installation and ART speed-profile compilation.

Download the measurements artifacts and run
`python3 internal/benchmark-app/report.py measurements-*/samples.jsonl`.
The report aggregates paired differences, including the difference in profile savings.
Positive savings mean the profile helped. A positive candidate delta means higher cost
except for savings. Treat results as emulator-specific. Each runner contributes multiple
pairs, so they are not independent machines.

For a local run, use a clean checkout and an isolated API 34 emulator at 720x1280, 320 dpi.
Set ANDROID_SERIAL to that emulator. Run the following from the repository root.
The script uninstalls and reinstalls only coil3.benchmark.app on that emulator.

```sh
GITHUB_SHA=$(git rev-parse HEAD) bash internal/benchmark-app/build.sh
python3 internal/benchmark-app/run.py
python3 internal/benchmark-app/report.py build/benchmarks/samples.jsonl
```
