#!/usr/bin/env python3
"""Verify the installed-library payload without executing the ARM64 ELFs."""
import re
import subprocess
import sys
import zipfile
from pathlib import Path

tool, libdir, *archive = sys.argv[1:]
libraries = sorted(Path(libdir).glob("libdiag_*.so"))
if len(libraries) != 14:
    raise SystemExit(f"Expected 14 native libraries, found {len(libraries)}")
for library in libraries:
    info = subprocess.check_output([tool, "-h", "-l", "--notes", str(library)], text=True)
    loads = [line.split() for line in info.splitlines() if line.strip().startswith("LOAD ")]
    if not re.search(r"Machine:\s+AArch64", info) or "Android" not in info:
        raise SystemExit(f"Not Android AArch64: {library}")
    if not loads or any(int(load[-1], 16) < 16384 or
                        (int(load[1], 16) - int(load[2], 16)) % 16384 for load in loads):
        raise SystemExit(f"Invalid LOAD alignment: {library}")
    has_interpreter = "/system/bin/linker64" in info
    if has_interpreter == (library.name in {"libdiag_device.so", "libdiag_presentation.so"}):
        raise SystemExit(f"Unexpected interpreter: {library}")
    if library.name == "libdiag_presentation.so":
        symbols = subprocess.check_output([tool, "--dyn-syms", "--wide", str(library)], text=True)
        exports = {
            match.group(1) for line in symbols.splitlines()
            if (match := re.search(r"\b(?:GLOBAL|WEAK)\s+(?:DEFAULT|PROTECTED)\s+(?!UND\b)\S+\s+(\S+)$", line))
        }
        prefix = "Java_com_nandogaming_ascension_diagnostics_PresentationActivity_"
        expected_exports = {prefix + name for name in ("open", "frame", "allocated", "close")}
        if exports != expected_exports:
            raise SystemExit(f"Unexpected presentation exports: {sorted(exports)}")
if archive:
    with zipfile.ZipFile(archive[0]) as apk:
        expected = {f"lib/arm64-v8a/{library.name}" for library in libraries}
        actual = {name for name in apk.namelist() if name.startswith("lib/")}
        if expected != actual or "assets/smoke.elf" not in apk.namelist():
            raise SystemExit("APK does not contain exactly the diagnostic payload")
        for library in libraries:
            if apk.read(f"lib/arm64-v8a/{library.name}") != library.read_bytes():
                raise SystemExit(f"APK modified the installed binary: {library.name}")
print("Verified 10 runtime tests, Vulkan host, runner, JNI device probe and JNI presentation: AArch64, 16 KiB LOAD alignment.")
