#!/bin/bash
set -eo pipefail

skip_checks=false
skip_instrumentation_tests=false

for arg in "$@"; do
    case "$arg" in
        --skip-checks)
            skip_checks=true
            ;;
        --skip-instrumentation-tests)
            skip_instrumentation_tests=true
            ;;
        --help|-h)
            cat <<'EOF'
Usage: ./test.sh [options]

On Linux, Android device tests are skipped with a warning if neither KVM nor
a connected Android device is available.

Options:
  --skip-checks                 Skip checkKotlinAbi and spotlessCheck.
  --skip-instrumentation-tests  Skip Android device tests.
  --help, -h                    Show this help message.
EOF
            exit 0
            ;;
        *)
            echo "Unknown option: $arg" >&2
            exit 1
            ;;
    esac
done

android_sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"

has_kvm() {
    local emulator=emulator
    if [[ -x "$android_sdk/emulator/emulator" ]]; then
        emulator="$android_sdk/emulator/emulator"
    fi
    if command -v "$emulator" >/dev/null; then
        "$emulator" -accel-check >/dev/null 2>&1
    else
        # Gradle can install the emulator on the first run.
        [[ -c /dev/kvm && -r /dev/kvm && -w /dev/kvm ]]
    fi
}

has_connected_device() {
    local adb=adb
    if [[ -x "$android_sdk/platform-tools/adb" ]]; then
        adb="$android_sdk/platform-tools/adb"
    fi
    "$adb" devices 2>/dev/null | grep -Eq '^[^[:space:]]+[[:space:]]+device[[:space:]]*$'
}

test_tasks=(
    allTests
    testDebugUnitTest
    testDebugScreenshotTestDefaultTestSuite
    verifyPaparazziDebug
    verifyRoborazziAndroidHostTest
    verifyRoborazziJvm
    jsTest
    wasmJsTest
)

if [[ "$skip_instrumentation_tests" != true ]]; then
    if [[ "$(uname -s)" == Linux ]] && ! has_kvm && ! has_connected_device; then
        echo "Warning: Skipping instrumentation tests. No KVM or connected Android device." >&2
    else
        test_tasks+=(androidDeviceTest)
    fi
fi

if [[ "$skip_checks" != true ]]; then
    test_tasks=(checkKotlinAbi spotlessCheck "${test_tasks[@]}")
fi

./gradlew "${test_tasks[@]}"
