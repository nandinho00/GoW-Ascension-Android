#!/usr/bin/env bash
set -euo pipefail

kit=$(cd "$(dirname "$0")/../.." && pwd)
out=${1:?Usage: build.sh OUTPUT_DIRECTORY [4|16]}
pages=${2:-16}
case "$pages" in
    4) flexible=OFF ;;
    16) flexible=ON ;;
    *) echo "Page alignment must be 4 or 16 KiB" >&2; exit 2 ;;
esac
mkdir -p "$out"
out=$(cd "$out" && pwd)
cache=${PS3KIT_ANDROID_CACHE:-"$out/downloads"}
mkdir -p "$cache"
cache=$(cd "$cache" && pwd)
cmake=${CMAKE:-cmake}
python=${PYTHON:-python3}
jobs=${JOBS:-4}

fetch() {
    local url=$1 file=$2 check=$3 digest=$4
    if [[ ! -f "$file" ]]; then
        local temporary
        temporary=$(mktemp "$file.XXXXXXXX")
        curl --fail --silent --show-error --location --retry 3 "$url" -o "$temporary"
        printf '%s  %s\n' "$digest" "$temporary" | "$check" --check -
        mv "$temporary" "$file"
    fi
    printf '%s  %s\n' "$digest" "$file" | "$check" --check -
}

# Google SDK repository metadata (repository2-3.xml) publishes SHA-1 for r28c.
ndk="$cache/android-ndk-r28c"
archive="$cache/android-ndk-r28c-linux.zip"
fetch https://dl.google.com/android/repository/android-ndk-r28c-linux.zip \
    "$archive" sha1sum a7b54a5de87fecd125a17d54f73c446199e72a64
printf '%s  %s\n' dfb20d396df28ca02a8c708314b814a4d961dc9074f9a161932746f815aa552f \
    "$archive" | sha256sum --check -
if [[ ! -f "$ndk/source.properties" ]]; then
    extract=$(mktemp -d "$cache/ndk.XXXXXXXX")
    unzip -q "$archive" -d "$extract"
    if ! mv -T "$extract/android-ndk-r28c" "$ndk"; then
        test -f "$ndk/source.properties"
        rm -rf "$extract/android-ndk-r28c"
    fi
    rmdir "$extract"
fi
grep -Eq '^Pkg.Revision[[:space:]]*=[[:space:]]*28\.2\.13676358$' "$ndk/source.properties"
toolchain="$ndk/build/cmake/android.toolchain.cmake"
readelf="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-readelf"
test -x "$readelf"

sdl_archive="$cache/SDL2-2.32.10.tar.gz"
sdl_source="$cache/SDL2-2.32.10"
# SHA-256 from the upstream release asset metadata.
fetch https://github.com/libsdl-org/SDL/releases/download/release-2.32.10/SDL2-2.32.10.tar.gz \
    "$sdl_archive" sha256sum 5f5993c530f084535c65a6879e9b26ad441169b3e25d789d83287040a9ca5165
if [[ ! -f "$sdl_source/CMakeLists.txt" ]]; then
    extract=$(mktemp -d "$cache/sdl.XXXXXXXX")
    tar -xzf "$sdl_archive" -C "$extract"
    if ! mv -T "$extract/SDL2-2.32.10" "$sdl_source"; then
        test -f "$sdl_source/CMakeLists.txt"
        rm -rf "$extract/SDL2-2.32.10"
    fi
    rmdir "$extract"
fi

build="$out/arm64-api35-page$pages"
prefix="$build/prefix"
common=(-G Ninja "-DCMAKE_TOOLCHAIN_FILE=$toolchain" -DANDROID_ABI=arm64-v8a
        -DANDROID_PLATFORM=android-35 "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=$flexible"
        -DANDROID_STL=c++_static -DCMAKE_BUILD_TYPE=RelWithDebInfo)

"$cmake" -S "$sdl_source" -B "$build/sdl" "${common[@]}" \
    -DCMAKE_EXPORT_COMPILE_COMMANDS=ON -DSDL_SHARED=OFF -DSDL_STATIC=ON -DSDL_STATIC_PIC=ON -DSDL_TEST=OFF \
    "-DCMAKE_INSTALL_PREFIX=$prefix"
"$cmake" --build "$build/sdl" --parallel "$jobs"
"$cmake" --install "$build/sdl"

graphics=(-DPS3RECOMP_RSX_VULKAN=OFF)
if [[ ${PS3KIT_ANDROID_VULKAN:-0} == 1 ]]; then
    shader_build="$build/glslang"
    shader_prefix="$build/glslang-prefix"
    if [[ -n ${PS3KIT_ANDROID_GLSLANG_PREFIX:-} ]]; then
        shader_prefix="$PS3KIT_ANDROID_GLSLANG_PREFIX"
    else
        "$kit/scripts/android/build-glslang.sh" "$ndk" "$shader_build" "$shader_prefix" "$flexible"
    fi
    test -f "$shader_prefix/lib/cmake/glslang/glslang-config.cmake"
    shader_cmake="$shader_prefix/lib/cmake"
    graphics=(-DPS3RECOMP_RSX_VULKAN=ON "-Dglslang_DIR=$shader_cmake/glslang"
              "-DSPIRV-Tools-opt_DIR=$shader_cmake/SPIRV-Tools-opt"
              "-DSPIRV-Tools_DIR=$shader_cmake/SPIRV-Tools")
fi
"$cmake" -S "$kit" -B "$build/ps3kit" "${common[@]}" "${graphics[@]}" \
    "-DSDL2_DIR=$prefix/lib/cmake/SDL2" "-DPython3_EXECUTABLE=$(command -v "$python")" \
    -DPS3RECOMP_BUILD_TESTS=ON -DCMAKE_EXPORT_COMPILE_COMMANDS=ON
"$cmake" --build "$build/ps3kit" --parallel "$jobs"

bin="$build/artifacts"
mkdir -p "$bin"
for target in ps3recomp_boot_smoke tests/android/test_spu_int_neon tests/android/test_spu_float_neon \
    tests/android/test_spu_shufb tests/android/test_spu_dma_fast tests/android/test_spu_coherency \
    tests/android/test_win32_compat test_spu_sdcrz \
    tests/fiber_switch/fiber_switch tests/sync_stress/sync_stress; do
    install -m 0755 "$build/ps3kit/$target" "$bin/${target##*/}"
done
if [[ ${PS3KIT_ANDROID_VULKAN:-0} == 1 ]]; then
    install -m 0755 "$build/ps3kit/ps3recomp_host" "$bin/ps3recomp_host"
    install -m 0755 "$build/ps3kit/libdiag_presentation.so" "$bin/libdiag_presentation.so"
    for notice in glslang-LICENSE.txt SPIRV-Tools-LICENSE SPIRV-Headers-LICENSE; do
        install -m 0644 "$shader_prefix/share/ps3kit-licenses/$notice" "$bin/$notice"
    done
else
    rm -f "$bin/ps3recomp_host" "$bin/libdiag_presentation.so"
fi
install -m 0644 "$build/ps3kit/smoke/smoke.elf" "$bin/smoke.elf"
install -m 0644 "$build/ps3kit/libps3recomp_runtime.a" "$bin/libps3recomp_runtime.a"
install -m 0644 "$ndk/NOTICE.toolchain" "$bin/NDK-NOTICE.toolchain"
install -m 0644 "$ndk/NOTICE" "$bin/NDK-NOTICE"
install -m 0644 "$kit/LICENSE" "$bin/PS3Kit-LICENSE"
install -m 0644 "$sdl_source/LICENSE.txt" "$bin/SDL2-LICENSE.txt"
"$python" "$kit/scripts/android/verify.py" "$readelf" "$build/ps3kit/compile_commands.json" \
    "$build/sdl/compile_commands.json" "$pages" "$bin" | tee "$bin/elf-report.txt"
