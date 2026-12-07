# God of War: Ascension — Native Android Port

GoW-Ascension-Android is an experimental native ARM64 port based on BilalReloaded's [GoW-Ascension-Recomp](https://github.com/bc160201983/GoW-Ascension-Recomp).

**Status: in development.** The v0.3 diagnostic APK passed all ten runtime tests on a POCO F5. A screen recording also shows all twelve graphics fixtures passing, including depth bounds. The v0.4 also passed all 14 offscreen graphics tests on the POCO F5. Opening the continuous 780 × 360 presentation closed the app on that device. The v0.4.1 records presentation startup and process exits for diagnosis. Game boot, gameplay, and frame rate remain unverified on Android.

- **Static recompilation.** Translate PS3 PowerPC PPU and Cell SPU code ahead of time and compile it for ARM64 with the Android NDK and Bionic.
- **Native Vulkan.** Translate RSX commands and shaders to Vulkan and SPIR-V. The graphics diagnostics render offscreen and display the resulting pixel readback in the app.
- **ARM NEON.** The runtime uses the existing ARM64 vector paths for SPU operations, with synthetic tests for integer and floating-point behavior, byte shuffles, DMA, and coherence.
- **Snapdragon and Adreno first.** The initial target is the POCO F5 with Snapdragon 7+ Gen 2 and Adreno 725. Qualcomm's system Vulkan driver is the first graphics validation target. Mesa Turnip is planned as an optional driver.

Development takes place on [android-arm64](https://github.com/nandinho00/GoW-Ascension-Android/tree/android-arm64). See the [technical audit](docs/ANDROID_PORT_AUDIT.md), [roadmap](docs/ANDROID_PORT_ROADMAP.md), [device runtime report](docs/PHASE_3_2_REPORT.md), and [Vulkan report](docs/PHASE_4_REPORT.md). Windows releases, PC benchmarks, and the original Windows build guide are in the [upstream PC documentation](docs/UPSTREAM_PC.md).

The diagnostic APK contains synthetic fixtures, with no game assets or game-derived code. For a future game build, use your own legally dumped copy. This fan project is unaffiliated with Sony Interactive Entertainment or Santa Monica Studio. God of War is a trademark of Sony Interactive Entertainment.

## Build the Android diagnostic APK

Use Linux x86-64 with CMake, Ninja, Python, JDK 21, Android SDK API 35 and Build Tools 35.0.0. Set `ANDROID_HOME` to the SDK, with NDK r28c installed as `ndk/28.2.13676358`.

```sh
diagnostics/build-apk.sh "$PWD/out/diagnostics"
```

The script builds the synthetic ARM64 fixtures and produces `Ascension-Runtime-Test-v0.4.2-arm64.apk`. For individual native build commands and Linux graphics validation, see the [Phase 4 presentation report](docs/PHASE_4_1_REPORT.md).

## Credits

- BilalReloaded and contributors developed the original Windows port. [GoW-Ascension-Recomp upstream](https://github.com/bc160201983/GoW-Ascension-Recomp)
- [ps3recomp](https://github.com/sp00nznet/ps3recomp) by sp00nznet and contributors: the recompiler, the runtime and the system libraries this port is built on (MIT). See `ps3kit/CONTRIBUTORS.md`.
- `ascension/tools/decrypt_self.py` comes from the [Twisted Metal](https://github.com/sp00nznet/twistedmetal) port (MIT).
- `ascension/launcher/app/unself.py` is a port of part of [RPCS3](https://github.com/RPCS3/rpcs3)'s `Crypto/unself.cpp` (GPL-2.0).
- RPCS3 community patches for God of War: Ascension 1.04 by ZEROx and illusion, ported to 1.00.
- AMD FidelityFX (MIT), SMAA (MIT), the ATRAC3+ decoder from PPSSPP / FFmpeg (LGPL-2.1), stb_image (public domain), SDL2 (zlib), FFmpeg (LGPL), the Cinzel font (SIL Open Font License).
- The launcher follows the look of FelipePrado0's [gow3_pc](https://github.com/FelipePrado0/gow3_pc) launcher.

## Licence

The port's own code (everything in `ascension/` unless a file says otherwise) is MIT, see `LICENSE`. `ps3kit/` is MIT (ps3recomp), see `ps3kit/LICENSE`. Third-party code keeps its own licence; the texts are in `licenses/`. `ascension/launcher/app/unself.py` is GPL-2.0 because it is derived from RPCS3.
