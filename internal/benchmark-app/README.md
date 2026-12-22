# Android benchmark comparisons

The Android benchmarks workflow compares the pull request merge commit with its base.
Manual runs compare the selected commit with itself on three GitHub-hosted runners.
Both sides of a same-commit comparison use copies of the same APKs. This measures
run-to-run noise, excluding rebuild variability. Results are informational.

Each runner uses one disposable API 34 emulator. Each of four paired rounds runs
the revisions back to back for each profile, then repeats those blocks in reverse.
This balances time drift within the round. The first revision and profile rotate
across rounds. Each installation starts three fresh processes per UI, giving six
launches per UI, revision and profile in each pair. Both grids use the same local JPEGs,
distinct cache keys, 6 MiB memory cache and 120 position-checked scroll steps.

- Creation measures the first ImageLoader builder through build(), excluding the first
  request. Pool the 12 launches before UI selection. Report elapsed and thread CPU time
  separately, averaging the middle eight observations of each. All raw times are saved.
- For each UI, compute nearest-rank P95 over all window frames during the six scrolls.
  Overrun is total duration minus each frame's own deadline. The missed fraction counts
  positive overruns. UI phase duration sums input, animation, layout and draw time.
  Retain the frame count, dropped report count and motion duration. A scroll step need
  not produce a distinct frame. Reject fewer than 60 frames or 40 loaded items.
- Report mean whole-process PSS after settling, mean growth since the initial viewport
  and mean of per-launch RSS peaks sampled at 100 ms intervals during motion. Brief peaks
  can be missed. Growth helps separate initial footprint variation from scrolling.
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
