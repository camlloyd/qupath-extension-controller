#!/usr/bin/env bash
# Rebuilds the bundled hidapi libraries. Run on macOS with the Xcode command line tools.
set -euo pipefail

VERSION=0.16.0
COMMIT=750c87abb03282a237297052b84522e6bb3c0616
WIN_ZIP_SHA256=ba51f9953914bb5071e8ca7b264271564f186d12f6e6c530f08c61f62e7fab3e

root="$(cd "$(dirname "$0")/.." && pwd)"
resources="$root/src/main/resources"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

git clone -q -c advice.detachedHead=false --depth 1 --branch "hidapi-$VERSION" \
    https://github.com/libusb/hidapi.git "$work/hidapi"
[ "$(git -C "$work/hidapi" rev-parse HEAD)" = "$COMMIT" ] || { echo "Unexpected hidapi commit" >&2; exit 1; }

build_mac() { # <clang arch> <JNA resource directory>
    mkdir -p "$resources/$2"
    clang -arch "$1" -mmacosx-version-min=11.0 -O2 -dynamiclib -install_name @rpath/libhidapi.dylib \
        -I "$work/hidapi/hidapi" "$work/hidapi/mac/hid.c" \
        -framework IOKit -framework CoreFoundation -o "$resources/$2/libhidapi.dylib"
}
build_mac arm64 darwin-aarch64
build_mac x86_64 darwin-x86-64

curl -sfL -o "$work/win.zip" "https://github.com/libusb/hidapi/releases/download/hidapi-$VERSION/hidapi-win.zip"
echo "$WIN_ZIP_SHA256  $work/win.zip" | shasum -a 256 -c -
mkdir -p "$resources/win32-x86-64"
unzip -jqo "$work/win.zip" x64/hidapi.dll -d "$resources/win32-x86-64"
