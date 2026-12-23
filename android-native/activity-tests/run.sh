#!/usr/bin/env bash
# Run under test-on-device.sh, with an already selected Android device.
set -euo pipefail
cd "$(dirname "$0")"
abi=$1
library=$2
sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
tools="$sdk/build-tools/${ANDROID_BUILD_TOOLS:-36.0.0}"
keystore="${ANDROID_USER_HOME:-$HOME/.android}/debug.keystore"
if [[ ! -f $keystore ]]; then
    echo "Build the debug sample first to generate the standard Android debug keystore." >&2
    exit 2
fi

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir -p "$work/lib/$abi"
cp "$library" "$work/lib/$abi/libcompose_tests.so"
"$tools/aapt2" link --manifest AndroidManifest.xml -I "$sdk/platforms/android-35/android.jar" \
    --min-sdk-version 24 --target-sdk-version 35 -o "$work/base.apk"
(cd "$work" && zip -q -0 base.apk "lib/$abi/libcompose_tests.so")
"$tools/zipalign" -P 16 -f 4 "$work/base.apk" "$work/aligned.apk"
"$tools/apksigner" sign --ks "$keystore" --ks-key-alias androiddebugkey \
    --ks-pass pass:android --out "$work/tests.apk" "$work/aligned.apk"

adb install -r "$work/tests.apk"
component=org.jetbrains.compose.androidnative.tests/android.app.NativeActivity
start=$(adb shell date +%s.%N | tr -d '\r')
adb shell am start -S -n "$component"
for ((i=0; i<120; i++)); do
    adb logcat -d -T "$start" -v brief -s ComposeNativeTests:I > "$work/log"
    if grep -q 'RESULT ' "$work/log"; then
        cat "$work/log"
        grep -Eq 'RESULT passed=[1-9][0-9]* ignored=[0-9]+ failed=0$' "$work/log"
        exit $?
    fi
    sleep 0.5
done
cat "$work/log"
echo "Timed out waiting for NativeActivity tests" >&2
exit 1
