#!/usr/bin/env bash
# Build a signed Android release and publish it as a GitHub release (Obtainium tracks these).
# Usage: scripts/release.sh            (version comes from android/app/build.gradle.kts versionName)
# Needs: android/keystore.properties (gitignored), gh logged in, a clean git tree on main.
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
cd "$root"

export JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home}"
version=$(sed -nE 's/.*versionName = "([^"]+)".*/\1/p' android/app/build.gradle.kts | head -1)
code=$(sed -nE 's/.*versionCode = ([0-9]+).*/\1/p' android/app/build.gradle.kts | head -1)
tag="v$version"

[ -f android/keystore.properties ] || { echo "missing android/keystore.properties (release signing)"; exit 1; }
[ -z "$(git status --porcelain)" ] || { echo "git tree not clean; commit first"; exit 1; }
git fetch -q origin
[ "$(git rev-parse HEAD)" = "$(git rev-parse origin/main)" ] || { echo "HEAD is not origin/main; push first"; exit 1; }
if gh release view "$tag" >/dev/null 2>&1; then echo "$tag already released; bump versionName and versionCode"; exit 1; fi

echo "1/3 test + build $tag (versionCode $code)"
(cd web && npm test --silent)
(cd android && ./gradlew -q testDebugUnitTest assembleRelease)
apk="android/app/build/outputs/apk/release/dial-$version.apk"
cp android/app/build/outputs/apk/release/app-release.apk "$apk"

echo "2/3 verify signature"
bt=$(ls -d /opt/homebrew/share/android-commandlinetools/build-tools/* | sort -V | tail -1)
PATH="$JAVA_HOME/bin:$PATH" "$bt/apksigner" verify "$apk"

echo "3/3 publish GitHub release"
prev=$(git describe --tags --abbrev=0 2>/dev/null || true)
notes=$(if [ -n "$prev" ]; then git log --pretty='- %s' "$prev"..HEAD; else echo "First release."; fi)
gh release create "$tag" "$apk" --title "Dial $version" --notes "$notes"
echo "released: $(gh release view "$tag" --json url -q .url)"
