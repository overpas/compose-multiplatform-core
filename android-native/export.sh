#!/usr/bin/env bash
# Package an independent sample and the two local repositories. Use a fresh destination.
set -euo pipefail
root=$(cd "$(dirname "$0")" && pwd)
out=${1:-"$root/build/distribution"}
skiko="$root/../../compose-android-native/compact/maven"
if [[ ! -d $skiko ]]; then skiko="$root/../../skiko-android-native/maven"; fi
skiko=${2:-"$skiko"}
if [[ ! -d $skiko/org/jetbrains/skiko/skiko-platform-androidnativearm64 ]]; then
    echo "Pass the Skiko Android Native Maven repository as the second argument." >&2
    exit 2
fi
if [[ ! -d $root/build/repo/org/jetbrains/compose/ui/ui-androidnativearm64 ||
      ! -d $root/build/repo/org/jetbrains/compose/ui/ui-android-native-services ]]; then
    echo "Publish the native libraries and the services JAR first. See android-native/README.md." >&2
    exit 2
fi

mkdir -p "$(dirname "$out")"
mkdir "$out"
sample="$out/ComposeAndroidNativeSample"
mkdir -p "$sample/gradle/wrapper" "$sample/androidApp" "$sample/shared"
cp "$root/../gradlew" "$root/../gradlew.bat" "$sample/"
cp "$root/../gradle/wrapper/"gradle-wrapper.{jar,properties} "$sample/gradle/wrapper/"
cp "$root/sample/gradle/android-native-dependencies.gradle.kts" "$sample/gradle/"
cp "$root/sample/"{gradle.properties,settings.gradle.kts,README.md} "$sample/"
for dir in . shared androidApp; do
    cp "$root/sample/$dir/build.gradle.kts" "$sample/$dir/"
    cp -R "$root/sample/$dir/src" "$sample/$dir/"
done

cp -R "$root/build/repo" "$out/maven"
cp -R "$skiko/org/jetbrains/skiko" "$out/maven/org/jetbrains/"
for notice in LICENSE NOTICE SKIA-LICENSE; do
    if [[ -f $skiko/$notice ]]; then cp "$skiko/$notice" "$out/maven/"; fi
done
cp "$root/../LICENSE.txt" "$out/maven/COMPOSE-LICENSE.txt"
cp "$root/../LICENSE.txt" "$out/"
echo "Run ./gradlew --console=plain :androidApp:assembleDebug in $sample"
