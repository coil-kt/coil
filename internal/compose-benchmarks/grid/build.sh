set -eu
cd "$(dirname "$0")"
cp -R scrolltest timing src/
cd src
grep -q 'include("scrolltest")' settings.gradle.kts || echo 'include("scrolltest")' >> settings.gradle.kts
grep -q 'include("timing")' settings.gradle.kts || echo 'include("timing")' >> settings.gradle.kts
git apply --check ../combined.patch
for v in main combined; do
    if [ "$v" = combined ]; then git apply ../combined.patch; fi
    ./gradlew --offline --max-workers=5 :scrolltest:assembleRelease -PprobeVariant="$v" > "../$v.log" 2>&1 || { tail -45 "../$v.log"; exit 1; }
    cp scrolltest/build/outputs/apk/release/scrolltest-release.apk "../$v.apk"
    tail -3 "../$v.log"
done
