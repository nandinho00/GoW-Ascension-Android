#!/usr/bin/env python3
"""Audit Android build flags and the staged ELF executables."""
import json
import re
import shlex
import subprocess
import sys
from pathlib import Path

readelf, runtime_db, sdl_db, pages, artifacts = sys.argv[1:]
alignment = int(pages) * 1024
bad_flag = re.compile(r"^(-m(?:sse|ssse|avx|fma|mmx|xop|bmi|aes|pclmul|popcnt)|-march=(?:x86|native)|/arch:)", re.I)
for database in (runtime_db, sdl_db):
    entries = json.loads(Path(database).read_text())
    if not entries:
        raise SystemExit(f"Empty compilation database: {database}")
    for entry in entries:
        flags = entry.get("arguments") or shlex.split(entry["command"])
        bad = [flag for flag in flags if bad_flag.match(flag)]
        triples = [flag.partition("=")[2] for flag in flags if flag.startswith("--target=")]
        triples += [value for flag, value in zip(flags, flags[1:]) if flag == "-target"]
        if bad or not triples or any(not re.fullmatch(r"aarch64-(?:none-)?linux-android35", triple)
                                     for triple in triples):
            raise SystemExit(f"Unexpected target or ISA flags in {entry['file']}: {flags}")
    print(f"{database}: {len(entries)} Android ARM64/API 35 commands")

def inspect(*args):
    return subprocess.check_output([readelf, *map(str, args)], text=True)

root = Path(artifacts)
archive = inspect("-h", root / "libps3recomp_runtime.a")
machines = re.findall(r"Machine:\s+(.+)", archive)
if not machines or any(machine != "AArch64" for machine in machines):
    raise SystemExit("Runtime archive contains unexpected object architecture")
print(f"Runtime archive: {len(machines)} AArch64 objects")

for exe in sorted(root.iterdir()):
    if not exe.is_file() or not exe.stat().st_mode & 0o111:
        continue
    info = inspect("-h", "-l", "-d", "--notes", exe)
    has_interpreter = "/system/bin/linker64" in info
    if (not re.search(r"Machine:\s+AArch64", info) or "Android" not in info or
            has_interpreter == (exe.name == "libdiag_presentation.so")):
        raise SystemExit(f"{exe.name}: expected Android AArch64 ELF")
    loads = [line.split() for line in info.splitlines() if line.lstrip().startswith("LOAD ")]
    if not loads or any(int(load[-1], 16) < alignment or
                        (int(load[1], 16) - int(load[2], 16)) % alignment for load in loads):
        raise SystemExit(f"{exe.name}: LOAD segments are incompatible with {pages} KiB pages")
    needed = re.findall(r"Shared library: \[([^]]+)\]", info)
    if set(needed) - {"libc.so", "libm.so", "libdl.so", "liblog.so", "libandroid.so", "libOpenSLES.so",
                      "libGLESv1_CM.so", "libGLESv2.so"}:
        raise SystemExit(f"{exe.name}: unexpected dependency {needed}")
    print(f"{exe.name}: {min(int(load[-1], 16) for load in loads):#x} LOAD alignment, {', '.join(needed)}")
