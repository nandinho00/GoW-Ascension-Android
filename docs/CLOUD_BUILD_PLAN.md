# Build reproduzível no Codex Cloud e GitHub Actions

## Estado observado

O Codex Cloud disponibilizou Debian 13 x86-64, GCC/G++ 14.2, Python 3.12, cinco CPUs lógicas, limite de memória de 32 GiB e cerca de 60 GiB livres na inspeção. O diretório de dependências e artefatos é `/workspace/.ascension-dev`, fora do checkout. O venv tem CMake 3.31.10, Ninja 1.13.2 e as dependências de `ps3kit/tools/requirements.txt`. O runtime SDL2 2.32.4 já estava presente. Os headers da mesma versão foram obtidos do índice assinado do Debian e extraídos em prefixo local. O CMake configurou com esse prefixo e os diretórios de inclusão multiarch. `python -m pip check` passou.

Comandos de validação, a partir de `/workspace/GoW-Ascension-Android`:

```sh
export PYTHONDONTWRITEBYTECODE=1
dev=/workspace/.ascension-dev
"$dev/venv/bin/cmake" --build "$dev/build" --parallel 4
"$dev/venv/bin/ctest" --test-dir "$dev/build" --output-on-failure
"$dev/build/ps3recomp_boot_smoke" "$dev/build/smoke/smoke.elf"
```

Execute cada etapa se a anterior concluir. Na auditoria, o build parou em `cellSpurs.c` e `zp_pool.inc`. Quatro testes CTest baseados em Python foram executados de forma independente com `ctest -R '^(spu_sdcrz|spurs_task_exit_code_initialize|spurs_taskset_size|spu_fnms_zero_extended)$'` e falharam na preparação da fixture nativa. No teste PPU independente, o código foi gerado mas GCC rejeitou a declaração de `vm_base` em `ps3kit/scratch/ppu_conformance.cpp`. O boot sintético ficou sem executável nesta revisão.

## Ferramentas e matriz proposta

- **Host Linux:** fixe imagem e toolchain em CI, instale `libsdl2-dev` com gerenciador autenticado, mantenha ambiente Python fixado e execute build/teste GCC e Clang. Para Vulkan headless, inclua headers Vulkan, Mesa lavapipe, glslang e SPIRV-Tools em versões declaradas. Faça teste de shader e raster separado do build que só usa fallback.
- **Cross Android:** valide NDK r28c como versão inicial e registre seu `source.properties` e o checksum oficial antes do uso. Compile SDL2 e glslang com a mesma ABI e API do runtime. Configure por `CMAKE_TOOLCHAIN_FILE`, `ANDROID_ABI=arm64-v8a` e inicialmente `ANDROID_PLATFORM=android-35`, coerente com Android 15 e 16. Separe ferramentas do host de bibliotecas do alvo e preserve C++20 e C17. Exija alinhamento 16 KiB para código próprio e dependências, incluindo empacotamento.
- **APK de fixture:** introduza Gradle Wrapper, AGP e JDK com versões fixadas e SDK Android da matriz quando houver shell Android. Configure um APK sintético com Activity e JNI, logging, SDL2 ou integração equivalente e Vulkan. Inspecione ELF via `llvm-readelf -h -l -d`, verifique os segmentos LOAD e o alinhamento do APK, e confirme que as dependências são Android ARM64.
- **Windows:** preserve scripts e opções de `ascension/scripts/windows/`. Rode build sintético com clang-cl e o SDK Windows em CI. Reserve a comparação do jogo para um ambiente com insumos próprios.
- **Aparelho:** teste `adb install`, execução, `adb logcat`, leitura de pixels, ciclo de vida, sync e profiling num POCO F5 em Android 15/16. Emulador pode verificar empacotamento e lifecycle. As medições de Adreno, Turnip, clocks e temperatura são do dispositivo.

Comando previsto para configurar o runtime cross depois de preparar dependências ARM64 e corrigir os bloqueios:

```sh
cmake -S ps3kit -B build/android-ps3kit -G Ninja \
  -DCMAKE_TOOLCHAIN_FILE="${ANDROID_NDK_ROOT:?}/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-35 \
  -DCMAKE_PREFIX_PATH="${ANDROID_DEPS_PREFIX:?}" \
  -DPS3RECOMP_RSX_VULKAN=ON -DPS3RECOMP_BUILD_TESTS=OFF
cmake --build build/android-ps3kit --target ps3recomp_runtime --parallel 4
```

Esse comando é um plano de compilação cruzada. Os testes CTest atuais compilam ou executam fixtures no host e precisam de integração separada para Android. Mantenha a suíte host habilitada na matriz e execute os binários Android por `adb`. O endpoint `dl.google.com/android/repository/android-ndk-r28c-linux.zip` respondeu HTTP 200 a HEAD. O NDK, SDK e Gradle Android ainda não foram instalados nem utilizados nesta auditoria.

## Proveniência e CI

Inclua revisão Git, versões de CMake, Ninja e NDK, versões e checksums de dependências, ABI, nível de API e flags CMake em cada relatório. Separe caches por toolchain/ABI/API e hash das dependências. Use geração sintética com `ps3kit/tools/make_smoke_elf.py` e `ps3kit/tools/gen_hle_nids.py`. Publique apenas APKs e relatórios de fixtures permitidas. Use workflow manual e infraestrutura privada se futuramente houver validação com dados de jogo próprios. Evite trafegar insumos do jogo em runners públicos e mantenha caches e logs privados.

Codex Cloud e GitHub Actions são opções para compilar ferramentas host, o runtime cruzado e o APK sintético após resolver os bloqueios. A execução do build completo depende dos insumos privados exigidos em `ascension/scripts/windows/prepare.ps1` e da futura automação equivalente em Linux. Nenhum ambiente Windows local é necessário para as fases de auditoria e runtime sintético Android.

## Configuração recomendada após a Fase 3

Use Linux x86-64 no Codex Cloud, mantenha CMake/Ninja e Python no host e reserve um cache gravável fora do checkout para os pacotes oficiais do NDK e SDL2. O script `ps3kit/scripts/android/build.sh` verifica os arquivos antes de extrair e separa os diretórios por ABI/API/alinhamento. Autorize downloads de `dl.google.com`, `github.com` e `release-assets.githubusercontent.com` caso a política de rede do ambiente ainda não cubra esses domínios. A preparação do host independe de SDK Android completo, Gradle e root. A execução em dispositivo requer um host com acesso ADB. [Resultados e comandos da Fase 3](PHASE_3_REPORT.md)
