#!/bin/bash
set -euo pipefail

# Extract only the library files from Debian 12 packages. Never install or run them.
packages=$1
root=$2
offline=$3
snapshot=https://snapshot.debian.org/archive/debian/20260712T000000Z

mkdir -p "$root"
cd "$root"
while read -r sha256 package; do
    archive="${package##*/}"
    if ! echo "$sha256  $archive" | shasum -a 256 -c --status 2>/dev/null; then
        if [[ "$offline" == true ]]; then
            echo "Missing or invalid $archive. Run this task once without --offline." >&2
            exit 1
        fi
        curl --proto '=https' -fsSL --retry 2 "$snapshot/$package" -o "$archive.tmp"
        echo "$sha256  $archive.tmp" | shasum -a 256 -c -
        mv "$archive.tmp" "$archive"
    fi
    tar -xOf "$archive" data.tar.xz |
        tar -xf - --exclude './usr/share' --exclude './usr/include' --exclude './etc'
done < "$packages"

# Debian ships absolute symlinks for some of glibc's libraries.
find . -type l -lname '/lib/*' | while read -r link; do
    ln -sfn "$root$(readlink "$link")" "$link"
done
for dir in usr/lib/*-linux-gnu; do
    ln -sfn libfontconfig.so.1 "$dir/libfontconfig.so"
    ln -sfn libGL.so.1 "$dir/libGL.so"
    ln -sfn libcrypt.so.1 "${dir#usr/}/libcrypt.so"
done
