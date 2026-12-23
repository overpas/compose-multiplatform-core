#!/usr/bin/env bash
# Run with a single selected adb device. In the UTM guest use
# android-bridge run ./android-native/test-on-device.sh [module ...]
set -euo pipefail
cd "$(dirname "$0")"
root=$PWD
modules=(ui-util ui-geometry ui-unit ui-graphics ui-text runtime runtime-retain animation-core
         ui-skiko ui ui-test foundation material3 verification graphics-shapes collection
         lifecycle-runtime lifecycle-runtime-testing lifecycle-viewmodel lifecycle-viewmodel-savedstate navigationevent
         savedstate kruth window-core material3-window-size-class material3-adaptive-navigation-suite
         adaptive-layout navigation-common navigation-testing navigation-compose navigation3-runtime
         navigation3-ui testutils-navigation)
if [[ ${1:-} == --no-build ]]; then
    skip_build=true
    shift
else
    skip_build=false
fi
if (($#)); then
    for mod in "$@"; do
        if [[ " ${modules[*]} " != *" $mod "* || "$mod" == *" "* ]]; then
            echo "Unknown module '$mod'. Choose from ${modules[*]}." >&2
            exit 2
        fi
    done
    modules=("$@")
fi

abi=$(adb shell getprop ro.product.cpu.abi | tr -d '\r')
case $abi in
    arm64-v8a) arch=Arm64 ;;
    armeabi-v7a) arch=Arm32 ;;
    x86_64) arch=X64 ;;
    x86) arch=X86 ;;
    *) echo "Unsupported ABI '$abi'" >&2; exit 2 ;;
esac
target="androidNative$arch"
reports="$root/build/device-tests/$abi"
mkdir -p "$reports"
echo "Running on $abi with Android API $(adb shell getprop ro.build.version.sdk | tr -d '\r')"

if ! $skip_build; then
    tasks=()
    for mod in "${modules[@]}"; do
        tasks+=(":$mod:linkDebugTestAndroidNative$arch")
        if [[ $mod == material3 ]]; then
            tasks+=(":material3:linkActivityTestsDebugSharedAndroidNative$arch")
        fi
    done
    echo "Building native tests. Gradle output goes to $reports/gradle.log"
    if ! ../gradlew -p "$root" --console=plain "${tasks[@]}" >"$reports/gradle.log" 2>&1; then
        tail -40 "$reports/gradle.log" >&2
        exit 1
    fi
fi

device="/data/local/tmp/compose-native-test-$$"
trap 'adb shell rm -f "$device" >/dev/null 2>&1 || true' EXIT
failures=0
total=0
skipped=0
run_binary() {
    local mod=$1 path="$root/build/$1" log="$reports/$1.log"
    if [[ $mod == verification ]]; then path="$root/verification/build"; fi
    adb push "$path/bin/$target/debugTest/test.kexe" "$device" >"$log" 2>&1 || return 1
    adb shell "chmod 700 $device && timeout 180 $device" >>"$log" 2>&1 || return 1
    local pass ignore
    pass=$(awk '/^\[  PASSED  \]/ {print $4}' "$log")
    ignore=$(awk '/^\[  SKIPPED \] [0-9]+ test/ {print $4}' "$log")
    [[ $pass =~ ^[1-9][0-9]*$ ]] || return 1
    echo "$mod passed=$pass ignored=${ignore:-0}"
    total=$((total + pass))
    skipped=$((skipped + ${ignore:-0}))
}

run_activity() {
    local log="$reports/material3-activity.log"
    local library="$root/build/material3/bin/$target/activityTestsDebugShared/libcompose_tests.so"
    ./activity-tests/run.sh "$abi" "$library" >"$log" 2>&1 || return 1
    local result
    result=$(grep 'RESULT ' "$log" | tail -1)
    [[ $result =~ passed=([0-9]+)[[:space:]]ignored=([0-9]+)[[:space:]]failed=0 ]] || return 1
    echo "material3-activity ${result##*RESULT }"
    total=$((total + BASH_REMATCH[1]))
    skipped=$((skipped + BASH_REMATCH[2]))
}

report_failure() {
    echo "Failed $1. See $reports/$1.log" >&2
    tail -10 "$reports/$1.log" >&2
    failures=$((failures + 1))
}
for mod in "${modules[@]}"; do
    run_binary "$mod" || report_failure "$mod"
    if [[ $mod == material3 ]]; then run_activity || report_failure material3-activity; fi
done
echo "Total passed=$total ignored=$skipped failed_suites=$failures"
((failures == 0))
