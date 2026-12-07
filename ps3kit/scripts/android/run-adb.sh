#!/usr/bin/env bash
set -euo pipefail
artifacts=${1:?Usage: run-adb.sh ARTIFACT_DIRECTORY}
adb=${ADB:-adb}
"$adb" wait-for-device
abi=$("$adb" shell getprop ro.product.cpu.abi | tr -d '\r')
api=$("$adb" shell getprop ro.build.version.sdk | tr -d '\r')
pages=$("$adb" shell getconf PAGE_SIZE | tr -d '\r')
printf 'Android ABI=%s API=%s PAGE_SIZE=%s\n' "$abi" "$api" "$pages"
[[ $abi == arm64-v8a && $api =~ ^[0-9]+$ && $api -ge 35 ]]
[[ $pages == 4096 || $pages == 16384 ]]
remote=$("$adb" shell mktemp -d /data/local/tmp/ps3kit.XXXXXXXX | tr -d '\r')
[[ $remote =~ ^/data/local/tmp/ps3kit\.[[:alnum:]]+$ ]]
trap '"$adb" shell rm -rf "$remote"' EXIT
tests=(test_spu_int_neon test_spu_float_neon test_spu_shufb test_spu_dma_fast
       test_spu_coherency test_win32_compat test_spu_sdcrz fiber_switch sync_stress)
for file in "${tests[@]}" ps3recomp_boot_smoke smoke.elf; do
    "$adb" push "$artifacts/$file" "$remote/$file"
done
for test in "${tests[@]}"; do
    "$adb" shell "cd '$remote' && chmod 700 '$test' && ./$test"
done
"$adb" shell "cd '$remote' && chmod 700 ps3recomp_boot_smoke && ./ps3recomp_boot_smoke smoke.elf"
