#!/bin/bash
set -eu
cd "$(dirname "$0")/src"
for v in "$@"; do
  echo "starting $v"
  python3 ../variants.py "$v"
  ./gradlew --offline --max-workers=4 -PenableComposeMetrics=true -PprobeVariant="$v" "${TASK:-:scrolltest:assembleRelease}" > "../$v.log" 2>&1 || { tail -45 "../$v.log"; exit 1; }
  python3 ../collect.py "$v"
  if [[ -z "${TASK:-}" ]]; then cp scrolltest/build/outputs/mapping/release/mapping.txt "../$v.mapping"; fi
  if [[ -z "${TASK:-}" ]]; then cp scrolltest/build/outputs/apk/release/scrolltest-release.apk "../$v.apk"; fi
  tail -3 "../$v.log"
done
