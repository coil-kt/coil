set -eu
cp -R replay/scrolltest replay/timing src/
(cd src && git apply -R ../combined.patch)
for v in main combined; do
    if [ "$v" = combined ]; then (cd src && git apply ../combined.patch); fi
    (cd src && ./gradlew --offline --max-workers=4 :scrolltest:assembleRelease :timing:assembleBenchmark -PprobeVariant="$v" > "../replay/$v.log" 2>&1) || { tail -25 "replay/$v.log"; exit 1; }
    cp src/scrolltest/build/outputs/apk/release/scrolltest-release.apk replay/"$v".apk
done
cp src/timing/build/outputs/apk/benchmark/timing-benchmark.apk replay/
cd replay
python3 -B setup.py
adb -s emulator-5572 install --no-incremental -r timing-benchmark.apk
diff expected.json hashes.json || echo 'Check rebuilt DEX differences'
caffeinate -i python3 -B replay.py
caffeinate -i python3 -B reverse.py
