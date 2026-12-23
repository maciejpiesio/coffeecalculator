#!/usr/bin/env bash
# Build a signed Android release and publish it as a GitHub release (Obtainium tracks these).
# Usage: scripts/release.sh            (version comes from android/gradle.properties dialVersionName)
# Needs: android/keystore.properties (gitignored), gh logged in, a clean git tree on main.
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
cd "$root"

export JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home}"
version=$(sed -nE 's/^dialVersionName=(.+)$/\1/p' android/gradle.properties)
code=$(sed -nE 's/^dialVersionCode=([0-9]+)$/\1/p' android/gradle.properties)
tag="v$version"

[ -f android/keystore.properties ] || { echo "missing android/keystore.properties (release signing)"; exit 1; }
[ -z "$(git status --porcelain)" ] || { echo "git tree not clean; commit first"; exit 1; }
git fetch -q origin
[ "$(git rev-parse HEAD)" = "$(git rev-parse origin/main)" ] || { echo "HEAD is not origin/main; push first"; exit 1; }
if gh release view "$tag" >/dev/null 2>&1; then echo "$tag already released; bump dialVersionName and dialVersionCode"; exit 1; fi

echo "1/3 test + build $tag (versionCode $code)"
(cd web && npm test --silent)
(cd android && ./gradlew -q testGithubDebugUnitTest assembleGithubRelease)
apk="android/app/build/outputs/apk/github/release/dial-$version.apk"
cp android/app/build/outputs/apk/github/release/app-github-release.apk "$apk"

echo "2/3 verify signature"
bt=$(ls -d /opt/homebrew/share/android-commandlinetools/build-tools/* | sort -V | tail -1)
PATH="$JAVA_HOME/bin:$PATH" "$bt/apksigner" verify "$apk"
# The bundled watch app must be signed with the same key, or the Data Layer will not pair them.
wear=$(mktemp -d); unzip -q -o "$apk" assets/wear/dial-wear.apk -d "$wear"
PATH="$JAVA_HOME/bin:$PATH" "$bt/apksigner" verify "$wear/assets/wear/dial-wear.apk"; rm -rf "$wear"

echo "3/3 publish GitHub release"
# Notes come from shared/data/changelog.json (the app shows the same entry); ChangelogTest fails without one.
notes=$(python3 -c 'import json,sys; r=next(r for r in json.load(open("shared/data/changelog.json")) if r["version"]==sys.argv[1]); print("\n".join("- "+i["en"] for i in r["items"])+"\n\n"+"\n".join("- "+i["pl"] for i in r["items"]))' "$version")
gh release create "$tag" "$apk" --title "Dial $version" --notes "$notes"
echo "released: $(gh release view "$tag" --json url -q .url)"
