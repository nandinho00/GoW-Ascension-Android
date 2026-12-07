#!/usr/bin/env bash
set -euo pipefail
host=$(realpath "${1:?caminho para ps3recomp_host}")
out=${2:?pasta de saída}
validator=${SPIRV_VAL:-spirv-val}
mkdir -p "$out"
out=$(realpath "$out")
export VK_INSTANCE_LAYERS=VK_LAYER_KHRONOS_validation
export VK_LOADER_DEBUG=layer
export PS3RECOMP_VK_GUEST_PROGRAMS=1
export PS3RECOMP_VK_WINDOW=0

for mode in clear draw tex tex-io shader depth mip rtt quads depthtex mrt mrt-a cube depthbounds; do
    args=()
    if [[ $mode != clear ]]; then args+=("--$mode"); fi
    mkdir -p "$out/$mode"
    PS3RECOMP_VK_SPIRV_DUMP="$out/$mode" PS3RECOMP_VK_DUMP="$out/$mode/frame.ppm" \
        timeout 30 "$host" --strict --frames=2 "${args[@]}" >"$out/$mode/run.log" 2>&1 && rc=0 || rc=$?
    if grep -Eq 'Validation Error|VUID-|UNASSIGNED-' "$out/$mode/run.log"; then
        cat "$out/$mode/run.log" >&2
        exit 1
    fi
    if ! grep -Eq 'Insert instance layer.*VK_LAYER_KHRONOS_validation' "$out/$mode/run.log"; then
        echo "Camada de validação ausente em $mode" >&2
        exit 1
    fi
    if [[ $rc == 77 && $mode == depthbounds ]]; then
        printf '%s UNSUPPORTED\n' "$mode"
        continue
    fi
    if [[ $rc != 0 ]]; then
        cat "$out/$mode/run.log" >&2
        exit "$rc"
    fi
    shopt -s nullglob
    shaders=("$out/$mode/"*.spv)
    for shader in "${shaders[@]}"; do
        "$validator" --target-env vulkan1.0 "$shader"
    done
    grep -q 'presented pixel: .* OK' "$out/$mode/run.log"
    printf '%s PASS (%s módulos SPIR-V)\n' "$mode" "${#shaders[@]}"
done
