#!/usr/bin/env bash
# Run from the root of a Coil checkout. Only the temporary export is modified.
set -euo pipefail

here=$(cd "$(dirname "$0")" && pwd)
repo=$(git rev-parse --show-toplevel)
suite=${1:-}
base=c4279ecc110ec90d48b26180780415aafded68d4
patch=
case "$suite" in
    desktop|android|grid|experiments/combined)
        base=40c817f986ac1c95868d0b11caa0145ead67a5cd ;;
    experiments/scroll) ;;
    experiments/restart) patch=fix.patch ;;
    experiments/preview) patch=early.patch ;;
    experiments/early-returns|experiments/read-only) patch=baseline.patch ;;
    experiments/singleton|experiments/singleton/replay) patch=annotated.patch ;;
    *) echo "Choose a suite listed in README.md" >&2; exit 1 ;;
esac
git cat-file -e "$base^{commit}"
work=$(mktemp -d "${TMPDIR:-/tmp}/coil-benchmark.XXXXXXXX")
cp -R "$here/$suite/." "$work/"
mkdir "$work/src"
git -C "$repo" archive "$base" | tar -x -C "$work/src"
cd "$work"

case "$suite" in
    desktop|android|grid|experiments/combined)
        (cd src && git apply --check ../combined.patch)
        printf '%s\n' "$work"
        exit 0 ;;
    experiments/singleton/replay)
        cp "$here/experiments/singleton/annotated.patch" . ;;
esac

if [[ -n "$patch" ]]; then
    (cd src && git apply "../$patch")
fi
cp -R scrolltest src/
printf '\ninclude("scrolltest")\n' >> src/settings.gradle.kts
case "$suite" in
    experiments/restart)
        cp -R src/coil-compose-core/src/commonMain core
        cp -R src/coil-compose/src/commonMain singleton ;;
    experiments/preview|experiments/early-returns)
        target=src/coil-compose-core/src/androidMain/kotlin/coil3/compose/internal
        mkdir -p "$target"
        cp *Probe.kt "$target/" ;;
    experiments/scroll)
        (cd src && git apply --check ../optimization.patch) ;;
esac
printf '%s\n' "$work"
