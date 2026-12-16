set -eu
cp Micro.kt src/scrolltest/src/main/kotlin/scroll/bench/MainActivity.kt
python3 variants.py current
cd src
./gradlew --offline --max-workers=4 -PenableComposeMetrics=true -PprobeVariant=micro :scrolltest:assembleRelease > ../microbuild.log 2>&1 || { tail -30 ../microbuild.log; exit 1; }
cp scrolltest/build/outputs/apk/release/scrolltest-release.apk ../micro.apk
cd ..
caffeinate -i python3 -B micro.py
