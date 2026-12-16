# Compose benchmarks

These standalone experiments compare Coil builds in real Compose scenes. They are independent
of the normal Gradle build. Run them from a full Coil clone with JDK 21, Python 3, and the
project's cached Gradle dependencies. The scripts were used on macOS with Apple silicon.

Run `prepare.sh` from the repository root. It copies one suite to a fresh temporary directory,
exports the pinned Coil commit into `src` and checks the patch or prepares the experiment.
Run the benchmark commands from that directory. Build scripts rewrite the disposable sources.
Use a fresh directory for each new sample set as some runners resume existing results.

## Desktop JVM

```sh
work=$(bash internal/compose-benchmarks/prepare.sh desktop) && cd "$work"
bash dependencies.sh
shasum -a 256 -c jmh.sha256
bash build.sh
bash jmh.sh compile
python3 -B run.py
bash crosscheck.sh
python3 -B analyze.py
python3 -B crossstats.py
python3 -B report.py
```

Open `report.html` for the JMH and alternating JVM comparisons. The workload renders
offscreen with Skia, so times exclude display presentation. See the [desktop notes](desktop/README.md)
for warmup, paired ordering and interpretation.

For the separate investigation of omitted placeholders and callbacks, run these commands in
the same temporary directory after compilation. The control JVM uses the changed JARs again.

```sh
javac -proc:none -cp 'classes:main/*' -d classes Matched.java
python3 -B variants.py stable early restart
python3 -B stress.py
bash suite.sh
bash follow.sh
python3 -B verify.py
python3 -B stats.py matched repeat stress omitted
python3 -B ordercheck.py matched repeat stress omitted
python3 -B null_report.py
```

## Android

Use a disposable emulator with the Android SDK, an API 37 ARM64 system image and a debug
signing key. The scripts install benchmark apps, change the display timeout and use fixed
emulator ports. Verify the AVD name, serial and display settings before running. The two
suites use the same package names. Run them separately.

```sh
work=$(bash internal/compose-benchmarks/prepare.sh android) && cd "$work"
bash build.sh
bash macrobuild.sh
bash emulator.sh &
adb -s emulator-5564 wait-for-device
# Wait for sys.boot_completed to be 1.
python3 -B setup.py
adb -s emulator-5564 install --no-incremental -r timing.apk
python3 -B run.py
bash runmacro.sh
python3 -B analyze.py
python3 -B crosscheck.py
python3 -B report.py .
```

See the [Android notes](android/README.md) for frame metrics and trace collection.
Use `prepare.sh grid` for the [animated grid and Perfetto controls](grid/README-grid.md)
on port 5572. The optional historical comparison uses the Android suite's `macro/`,
`macro-results.csv` and `traces/` in the grid working directory.

## Earlier experiments

Pass the directory name below to the same preparation script. The experiment notes describe
the original runs. After preparation, skip the manual archive, initial patch and module setup
instructions and start at the build commands. The scroll experiment still applies its
optimization patch between builds.

| Directory | What it tests |
| --- | --- |
| [experiments/scroll](experiments/scroll) | Original LazyColumn comparison |
| [experiments/combined](experiments/combined) | Combined changes against main |
| [experiments/restart](experiments/restart) | Restartable wrappers and helper annotations |
| [experiments/read-only](experiments/read-only) | Read-only composables |
| [experiments/singleton](experiments/singleton) | Singleton factory setter and separate replay |
| [experiments/preview](experiments/preview) | Preview handler lookup |
| [experiments/early-returns](experiments/early-returns) | Request construction and subcomposition |

The paired suites pin main at `40c817f98`. Earlier experiments use `c4279ecc1` plus their
individual patches. The branch contains source and scripts only. Historical measurements,
HTML reports, compiler dumps, binary dependencies and traces referenced by the original
notes are generated artifacts. Some report templates include commentary about the original
measurements. Use the generated CSV and JSON files for comparisons on another machine.
