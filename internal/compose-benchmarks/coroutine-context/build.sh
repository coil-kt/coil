#!/usr/bin/env bash
set -euo pipefail

# Build the same revision twice. Restore only the old context wrapper for the baseline.
repo=$(git rev-parse --show-toplevel)
bench=$(cd "$(dirname "$0")" && pwd)
revision=bd1f5befc5fc18fc0653e4c63af750dfba260ba9
wrapper=coil-compose-core/src/commonMain/kotlin/coil3/compose/internal/ForwardingCoroutineContext.kt
cd "$bench"
mkdir -p build
cd build
work=$(mktemp -d "$PWD/run.XXXXXXXX")
echo "Build directory: $work"
cd "$work"
mkdir src jmh
git -C "$repo" archive "$revision" | tar -xf - -C src
cp -R "$bench/desktopbench" src/
printf '\ninclude("desktopbench")\n' >> src/settings.gradle.kts

for item in \
    org/openjdk/jmh/jmh-core/1.37/jmh-core-1.37 \
    org/openjdk/jmh/jmh-generator-annprocess/1.37/jmh-generator-annprocess-1.37 \
    net/sf/jopt-simple/jopt-simple/5.0.4/jopt-simple-5.0.4 \
    org/apache/commons/commons-math3/3.6.1/commons-math3-3.6.1
do
    curl -fsS --proto '=https' --retry 2 --max-time 45 \
        "https://repo.maven.apache.org/maven2/$item.jar" -o "jmh/${item##*/}.jar"
done
shasum -a 256 -c "$bench/jmh.sha256"

for version in base context; do
    ref=$revision
    if [[ $version == base ]]; then ref="$revision^"; fi
    git -C "$repo" show "$ref:$wrapper" > "src/$wrapper"
    (cd src && ./gradlew --no-configuration-cache --max-workers=4 "$@" :desktopbench:gather)
    python3 - "$version" <<'PY'
from pathlib import Path
import os, shutil, sys

dest = Path(sys.argv[1])
dest.mkdir()
paths = Path("src/desktopbench/build/paths.txt").read_text().split(os.pathsep)
for i, path in enumerate(paths):
    jar = Path(path)
    shutil.copyfile(jar, dest / f"{i:03}-{jar.name}")
PY
done

python3 - <<'PY'
import hashlib
from pathlib import Path

def hashes(folder):
    return {p.name: hashlib.sha256(p.read_bytes()).hexdigest() for p in Path(folder).glob("*.jar")}

base, context = hashes("base"), hashes("context")
assert base.keys() == context.keys()
changed = [name for name in base if base[name] != context[name]]
assert len(changed) == 1 and "coil-compose-core-jvm" in changed[0], changed
print("Changed jar:", changed[0])
PY
mkdir classes
javac -cp 'base/*:jmh/*' -processor org.openjdk.jmh.generators.BenchmarkProcessor \
    -d classes "$bench/Frames.java" "$bench/Matched.java"
echo "Run python3 run.py build/$(basename "$work") from $bench"
