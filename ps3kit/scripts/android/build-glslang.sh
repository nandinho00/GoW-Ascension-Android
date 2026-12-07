#!/usr/bin/env bash
set -euo pipefail
ndk=${1:?NDK}
work=${2:?diretório de build}
prefix=${3:?prefixo Android}
pages=${4:-ON}
mkdir -p "$work"
work=$(cd "$work" && pwd)
fetch() {
    local repo=$1 revision=$2 checksum=$3 dest=$4
    local archive="$work/${repo##*/}-$revision.tar.gz"
    if [[ ! -f "$archive" ]]; then
        curl -fsSL --retry 4 "https://codeload.github.com/$repo/tar.gz/$revision" -o "$archive.part"
        mv "$archive.part" "$archive"
    fi
    printf '%s  %s\n' "$checksum" "$archive" | sha256sum -c -
    mkdir -p "$dest"
    tar -xf "$archive" -C "$dest" --strip-components=1
}
src="$work/source"
fetch KhronosGroup/glslang 1062752a891c95b2bfeed9e356562d88f9df84ac 46a05bba7675a3ab1912a0908183b9eee8daa06bb8047943bac54a6f0de2cfce "$src"
fetch KhronosGroup/SPIRV-Tools 4d2f0b40bfe290dea6c6904dafdf7fd8328ba346 41481a45441d92b2404aa06bdecbb0302f22636335be4e19023632c83fa89aa1 "$src/External/spirv-tools"
fetch KhronosGroup/SPIRV-Headers 3f17b2af6784bfa2c5aa5dbb8e0e74a607dd8b3b 2301e11e5c77213258d6863bf4e6c607a8c6431fa8336e98ac6a2131bd6284f8 "$src/External/spirv-tools/external/spirv-headers"
cmake=${CMAKE:-cmake}
"$cmake" -S "$src" -B "$work/build" -G Ninja \
    "-DCMAKE_TOOLCHAIN_FILE=$ndk/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-35 -DANDROID_STL=c++_static \
    "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=$pages" "-DCMAKE_INSTALL_PREFIX=$prefix" \
    -DCMAKE_BUILD_TYPE=Release '-DCMAKE_CXX_FLAGS_RELEASE=-O1 -DNDEBUG' \
    -DENABLE_OPT=ON -DENABLE_HLSL=ON -DENABLE_GLSLANG_BINARIES=OFF \
    -DGLSLANG_TESTS=OFF -DSPIRV_SKIP_EXECUTABLES=ON -DSPIRV_SKIP_TESTS=ON -DBUILD_SHARED_LIBS=OFF
"$cmake" --build "$work/build" --parallel "${JOBS:-3}"
"$cmake" --install "$work/build"
licenses="$prefix/share/ps3kit-licenses"
install -d "$licenses"
install -m 0644 "$src/LICENSE.txt" "$licenses/glslang-LICENSE.txt"
install -m 0644 "$src/External/spirv-tools/LICENSE" "$licenses/SPIRV-Tools-LICENSE"
install -m 0644 "$src/External/spirv-tools/external/spirv-headers/LICENSE" "$licenses/SPIRV-Headers-LICENSE"
