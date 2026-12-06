#!/usr/bin/env bash
# Builds Noview, the AF9 fork of EMI (Forge, 1.20.1): upstream's tag (upstream.properties) with the patches of patches/ applied.
# Usage: emi-fork/build.sh   (JDK 17 on PATH / JAVA_HOME). The jar lands in emi-fork/dist/Noview-<version>+1.20.1+forge.jar.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
repo="$(grep '^repo=' "$here/upstream.properties" | cut -d= -f2-)"
tag="$(grep '^tag=' "$here/upstream.properties" | cut -d= -f2-)"
work="${AF9_EMI_WORK:-$here/.build}"

rm -rf "$work"
git clone --quiet -c core.autocrlf=false --depth 1 --branch "$tag" "$repo" "$work"
cd "$work"
git config user.name "AF9"
git config user.email "af9@localhost"
git config core.autocrlf false
shopt -s nullglob
for patch in "$here"/patches/*.patch; do
    echo "applying $(basename "$patch")"
    git am --quiet --keep-cr --3way "$patch"
done
chmod +x gradlew
# RELEASE makes the version a plain 1.1.24-af9.N instead of a -SNAPSHOT one
RELEASE=1 ./gradlew :forge:build --no-daemon --max-workers=2 -x test
mkdir -p "$here/dist"
jar="$(ls forge/build/libs/Noview-*+forge.jar | grep -v -e sources -e dev-shadow | head -1)"
cp "$jar" "$here/dist/"
echo "EMI fork built: emi-fork/dist/$(basename "$jar")"
