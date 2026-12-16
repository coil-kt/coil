set -eu
cp -R timing src/
cd src
grep -q 'include("timing")' settings.gradle.kts || echo 'include("timing")' >> settings.gradle.kts
./gradlew --offline --max-workers=4 :timing:assembleBenchmark -PprobeVariant=combined > ../macrobuild.log 2>&1 || { tail -32 ../macrobuild.log; exit 1; }
cp timing/build/outputs/apk/benchmark/timing-benchmark.apk ../timing.apk
