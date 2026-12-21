#!/usr/bin/env bash
# Build both sides in disposable trees, with the same benchmark code and inputs.
set -euo pipefail
root=$PWD
out=$root/build/benchmarks
mkdir -p "$out"
for side in base candidate; do
    revision=$GITHUB_SHA
    if [[ $side == base ]]; then revision=${BASE_SHA:-$GITHUB_SHA}; fi
    git rev-parse --verify "$revision^{commit}" > "$out/$side.sha"
    if [[ $side == candidate ]] && cmp -s "$out/base.sha" "$out/candidate.sha"; then
        cp "$out/base-on.apk" "$out/candidate-on.apk"
        cp "$out/base-off.apk" "$out/candidate-off.apk"
        continue
    fi
    dir=$(mktemp -d)
    git archive "$revision" | tar -x -C "$dir"
    git archive "$GITHUB_SHA" internal/benchmark-app internal/test-utils/src/androidMain/assets | tar -x -C "$dir"
    (
        cd "$dir"
        if ! grep -q '"internal:benchmark-app"' settings.gradle.kts; then
            echo 'include("internal:benchmark-app")' >> settings.gradle.kts
        fi
        for profile in on off; do
            if [[ $profile == off ]]; then
                for module in coil-core coil-compose-core; do
                    mv "$module/src/androidMain/generated/baselineProfiles/baseline-prof.txt" "$module.txt"
                done
            fi
            ./gradlew --max-workers=2 :internal:benchmark-app:assembleRelease
            cp internal/benchmark-app/build/outputs/apk/release/*.apk "$out/$side-$profile.apk"
        done
    )
done
if [[ ${GITHUB_ACTIONS:-} == true ]]; then ./gradlew --stop; fi
