#!/usr/bin/env bash
set -euo pipefail

here=$(cd "$(dirname "$0")" && pwd)
repo=$(dirname "$here")
sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:?Defina ANDROID_HOME com SDK Android 35}}
out=${1:?Uso: build-apk.sh DIRETORIO_DE_SAIDA [ARTEFATOS_VULKAN_16K]}
mkdir -p "$out"
out=$(cd "$out" && pwd)
export ANDROID_HOME="$sdk"
export PYTHONDONTWRITEBYTECODE=1

if [[ $# -ge 2 ]]; then
    fixtures=$(cd "$2" && pwd)
else
    PS3KIT_ANDROID_VULKAN=1 "$repo/ps3kit/scripts/android/build.sh" "$out/native" 16
    fixtures="$out/native/arm64-api35-page16/artifacts"
fi
ndk="$sdk/ndk/28.2.13676358"
grep -Eq '^Pkg.Revision[[:space:]]*=[[:space:]]*28\.2\.13676358$' "$ndk/source.properties"
toolbin="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
sdktools="$sdk/build-tools/35.0.0"
payload="$out/payload"
libs="$payload/jniLibs/arm64-v8a"
mkdir -p "$libs" "$payload/assets"

tests=(ps3recomp_boot_smoke fiber_switch sync_stress test_win32_compat test_spu_sdcrz
       test_spu_int_neon test_spu_float_neon test_spu_shufb test_spu_dma_fast test_spu_coherency ps3recomp_host)
for test in "${tests[@]}"; do
    install -m 0755 "$fixtures/$test" "$libs/libdiag_$test.so"
done
install -m 0755 "$fixtures/libdiag_presentation.so" "$libs/libdiag_presentation.so"
install -m 0644 "$fixtures/smoke.elf" "$payload/assets/smoke.elf"
mkdir -p "$payload/assets/licenses"
for notice in PS3Kit-LICENSE SDL2-LICENSE.txt NDK-NOTICE NDK-NOTICE.toolchain \
              glslang-LICENSE.txt SPIRV-Tools-LICENSE SPIRV-Headers-LICENSE; do
    install -m 0644 "$fixtures/$notice" "$payload/assets/licenses/$notice"
done

cc="$toolbin/aarch64-linux-android35-clang"
"$cc" -Wall -Wextra -Werror -O2 -fPIE -pie -Wl,-z,max-page-size=16384 \
    "$here/native/runner.c" -o "$libs/libdiag_runner.so"
"$cc" -Wall -Wextra -Werror -O2 -fPIC -shared -Wl,-z,max-page-size=16384 \
    "$here/native/device.c" -ldl -o "$libs/libdiag_device.so"

python3 "$here/verify-apk.py" "$toolbin/llvm-readelf" "$libs"
for attempt in 1 2 3; do
    log="$out/gradle-build.log"
    if "${GRADLE:-$here/gradlew}" -p "$here" --no-daemon ":app:assembleDebug" "-PdiagnosticPayload=$payload" 2>&1 | tee "$log"; then
        break
    fi
    if [[ $attempt == 3 ]] || ! grep -Eqi '(HTTP|status code).*429|Too Many Requests' "$log"; then
        exit 1
    fi
    sleep "$((attempt * 20))"
done
apk="$out/Ascension-Runtime-Test-v0.4.1-arm64.apk"
install -m 0644 "$here/app/build/outputs/apk/debug/app-debug.apk" "$apk"
"$sdktools/apksigner" verify --verbose "$apk"
"$sdktools/zipalign" -c -P 16 4 "$apk"
"$sdktools/aapt2" dump badging "$apk" | grep -E '^(package:|sdkVersion:|targetSdkVersion:|native-code:)'
manifest=$("$sdktools/aapt2" dump xmltree --file AndroidManifest.xml "$apk")
grep -E 'extractNativeLibs.*=true' <<< "$manifest"
python3 "$here/verify-apk.py" "$toolbin/llvm-readelf" "$libs" "$apk"
sha256sum "$apk"
