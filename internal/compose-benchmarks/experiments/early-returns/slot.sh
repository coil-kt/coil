set -eu
python3 variants.py both
python3 slot-build.py
cd src
./gradlew --offline --max-workers=4 -PenableComposeMetrics=true -PprobeVariant=slotbench :scrolltest:assembleRelease > ../slotbuild.log 2>&1 || { tail -30 ../slotbuild.log; exit 1; }
cp scrolltest/build/outputs/apk/release/scrolltest-release.apk ../slotbench.apk
cd ..
mkdir -p reports/slotbench
python3 collect.py slotbench
caffeinate -i python3 -B slot-run.py
