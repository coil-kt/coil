set -eu
cd "$(dirname "$0")"
cp -R desktopbench src/
cd src
grep -q 'include("desktopbench")' settings.gradle.kts || echo 'include("desktopbench")' >> settings.gradle.kts
runBuild() {
    ./gradlew --offline --max-workers=4 --no-configuration-cache :desktopbench:gather > "../$1-build.log" 2>&1 || { tail -45 "../$1-build.log"; exit 1; }
    mkdir -p "../$1"
    (cd .. && python3 -B stage.py "$1")
    tail -2 "../$1-build.log"
}
if git apply -R --check ../combined.patch 2>/dev/null; then git apply -R ../combined.patch; fi
runBuild main
git apply ../combined.patch
runBuild changed
