#!/usr/bin/env python3
"""Verify SDCRZ storage controls using synthetic data and real channels."""
import os
import subprocess
import sys
import tempfile
from pathlib import Path

if os.name == "nt":
    print("SKIP: SDCRZ fixture currently requires a POSIX C compiler")
    raise SystemExit(0)
root = Path(__file__).resolve().parents[1]
env = {k: v for k, v in os.environ.items()
       if not k.startswith(("SPU_", "SPURS_", "YDKJ_", "LBP_", "GH3_"))}
with tempfile.TemporaryDirectory(prefix="spu-sdcrz-") as tmp:
    if len(sys.argv) > 1:
        binary = Path(sys.argv[1]).resolve()
    else:
        build = Path(tmp) / "build"
        subprocess.run(["cmake", "-S", str(root), "-B", str(build),
                        "-DPS3RECOMP_BUILD_TESTS=ON",
                        f"-DPython3_EXECUTABLE={sys.executable}"], check=True)
        subprocess.run(["cmake", "--build", str(build), "--target", "test_spu_sdcrz"],
                       check=True)
        binary = build / "test_spu_sdcrz"
    subprocess.run([str(binary)], check=True, timeout=10, env=env, cwd=tmp)
