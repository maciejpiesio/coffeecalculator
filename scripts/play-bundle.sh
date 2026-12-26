#!/usr/bin/env bash
# Build the signed Google Play bundles (phone + watch, flavor play) into dist/play/ for upload in Play Console.
# Usage: scripts/play-bundle.sh   (version from android/gradle.properties)
# Needs: android/keystore.properties. The same key is the Play app signing key (uploaded once with PEPK) and the upload key.
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
cd "$root"

export JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home}"
version=$(sed -nE 's/^dialVersionName=(.+)$/\1/p' android/gradle.properties)
[ -f android/keystore.properties ] || { echo "missing android/keystore.properties (signing)"; exit 1; }

echo "1/3 test + bundle $version"
(cd web && npm test --silent)
(cd android && ./gradlew -q testPlayDebugUnitTest bundlePlayRelease :wear:bundlePlayRelease)

out="dist/play"; mkdir -p "$out"
cp android/app/build/outputs/bundle/playRelease/app-play-release.aab "$out/dial-$version.aab"
cp android/wear/build/outputs/bundle/playRelease/wear-play-release.aab "$out/dial-wear-$version.aab"

echo "2/3 verify signatures"
for f in "$out/dial-$version.aab" "$out/dial-wear-$version.aab"; do
  "$JAVA_HOME/bin/jarsigner" -verify "$f" | grep -q "jar verified" || { echo "not signed: $f"; exit 1; }
done

echo "3/3 check: no sideload permission, distinct versionCodes"
bt=$(ls -d /opt/homebrew/share/android-commandlinetools/build-tools/* | sort -V | tail -1)
for f in "$out/dial-$version.aab" "$out/dial-wear-$version.aab"; do
  ! unzip -p "$f" base/manifest/AndroidManifest.xml | grep -aq REQUEST_INSTALL_PACKAGES || { echo "REQUEST_INSTALL_PACKAGES in $f"; exit 1; }
done
# Play refuses two bundles of one package with the same versionCode: phone dialVersionCode, watch + 1000000.
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
vc() { rm -f "$tmp/m.zip" "$tmp/AndroidManifest.xml"; unzip -p "$1" base/manifest/AndroidManifest.xml > "$tmp/AndroidManifest.xml"
  (cd "$tmp" && zip -q m.zip AndroidManifest.xml); "$bt/aapt2" dump xmltree --file AndroidManifest.xml "$tmp/m.zip" | sed -nE 's/.*versionCode\(0x[0-9a-f]+\)=([0-9]+).*/\1/p'; }
phone=$(vc "$out/dial-$version.aab"); watch=$(vc "$out/dial-wear-$version.aab")
[ -n "$phone" ] && [ "$watch" = "$((phone + 1000000))" ] || { echo "versionCodes wrong: phone '$phone', watch '$watch'"; exit 1; }
echo "versionCode: phone $phone, watch $watch"
ls -lh "$out"
