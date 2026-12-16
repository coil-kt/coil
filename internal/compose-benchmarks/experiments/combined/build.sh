set -eu
cd "$(dirname "$0")"
python3 setup.py
cd src
git apply --check ../combined.patch
for v in main combined; do
  if [ "$v" = combined ]; then git apply ../combined.patch; fi
  ./gradlew --offline --max-workers=4 :scrolltest:assembleRelease -PprobeVariant="$v" > "../$v.log" 2>&1 || { tail -32 "../$v.log"; exit 1; }
  cp scrolltest/build/outputs/apk/release/scrolltest-release.apk "../$v.apk"
  tail -3 "../$v.log"
done
