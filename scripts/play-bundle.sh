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

echo "3/3 check: no sideload permission in the Play bundles"
bt=$(ls -d /opt/homebrew/share/android-commandlinetools/build-tools/* | sort -V | tail -1)
for f in "$out/dial-$version.aab" "$out/dial-wear-$version.aab"; do
  ! unzip -p "$f" base/manifest/AndroidManifest.xml | grep -aq REQUEST_INSTALL_PACKAGES || { echo "REQUEST_INSTALL_PACKAGES in $f"; exit 1; }
done
ls -lh "$out"
