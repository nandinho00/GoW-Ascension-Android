# Fase 3 — PS3Kit nativo em Android ARM64 e Bionic

A partir de `768bb03`, o runtime do PS3Kit, o boot PPU sintético e nove executáveis adicionais foram compilados e vinculados para `arm64-v8a`, Android API 35, nas variantes ELF de 4 e 16 KiB. A máquina Cloud era Linux x86-64, sem aparelho ADB ou ambiente Android ARM64 disponível. A execução no POCO F5 e a paridade NEON em dispositivo permanecem pendentes.

## Ferramentas e reprodução

Usei NDK r28c `28.2.13676358`, Clang do NDK 19.0.1 (`r530567e`), CMake 3.31.10, Ninja 1.13.2, Python 3.12 e SDL2 2.32.10. O SDK metadata oficial informa 722.261.334 bytes e SHA-1 `a7b54a5de87fecd125a17d54f73c446199e72a64` para o NDK Linux. O script verifica esse valor e o SHA-256 `dfb20d396df28ca02a8c708314b814a4d961dc9074f9a161932746f815aa552f`, calculado sobre o arquivo conferido. O SHA-256 do SDL2 coincide com o digest da release upstream: `5f5993c530f084535c65a6879e9b26ad441169b3e25d789d83287040a9ca5165`. [Metadados do Android SDK](https://dl.google.com/android/repository/repository2-3.xml) · [Release do SDL2](https://github.com/libsdl-org/SDL/releases/tag/release-2.32.10)

Em um host Linux x86-64 com Bash, CMake, Ninja, Python 3.10+, curl, unzip e tar:

```sh
export PYTHONDONTWRITEBYTECODE=1
export PS3KIT_ANDROID_CACHE=/tmp/ps3kit-android-cache
export JOBS=4
ps3kit/scripts/android/build.sh /tmp/ps3kit-stage 16
ps3kit/scripts/android/build.sh /tmp/ps3kit-stage 4
```

O script compila SDL2 estático no prefixo do alvo, usa Python do host para gerar exclusivamente a fixture e monta os artefatos sob `arm64-api35-page16/artifacts` ou `arm64-api35-page4/artifacts`. Use a variante de 16 KiB também em aparelhos de 4 KiB. A segunda variante permite conferir o comportamento e o alinhamento do build de 4 KiB. O workflow do GitHub publica as fixtures sintéticas e os avisos de licença. A biblioteca estática fica disponível na saída local do script.

## Evidência

| Checagem | Resultado |
| --- | --- |
| Build cruzado padrão PS3Kit com SDL2 e fixtures | Concluído nas duas variantes |
| `compile_commands.json` | 199 comandos do PS3Kit e 186 do SDL2 por variante, incluindo a montagem da fibra. Todos apontam para AArch64/API 35 e passaram na verificação de flags x86/SSE/AVX/FMA |
| `llvm-readelf` no runtime | 166 objetos AArch64 em `libps3recomp_runtime.a` por variante |
| `llvm-readelf` nos executáveis | Dez AArch64 PIE com `/system/bin/linker64`, notas Android e bibliotecas Android. Alinhamento e congruência de todos os segmentos LOAD conferidos, `0x1000` ou `0x4000` conforme a variante |
| Bionic API 35 | A compilação da sonda rejeitou `getcontext`, `makecontext` e `swapcontext` por ausência de declarações. A libc do sysroot também não exporta esses símbolos nem `setcontext`. `pthread_cond_clockwait` está presente |
| NEON, DMA, reservas, fibra, timer e boot em Android | Binários vinculados. Execução em Android pendente |
| Regressão Linux x86-64 com GCC 14.2 e Clang 19.1.7 | Build padrão, 8/8 CTest, boot sintético com 11 marcadores e três flips, 1.533 verificações PPU e 356 verificações do shim em cada compilador |

Os executáveis são `ps3recomp_boot_smoke`, `fiber_switch`, `sync_stress`, `test_win32_compat`, `test_spu_sdcrz`, `test_spu_int_neon`, `test_spu_float_neon`, `test_spu_shufb`, `test_spu_dma_fast` e `test_spu_coherency`. As fixtures NEON conservam as comparações com as referências escalares. A confirmação de paridade bit a bit, incluindo xfloat e zeros com sinal, exige executar os testes no alvo. O boot Linux usa a configuração padrão sem janela. A opção Vulkan, FFmpeg, Windows e gameplay ficaram fora da validação.

A regressão Linux repetiu os comandos do [relatório da Fase 2](PHASE_2_REPORT.md), com `CC=gcc CXX=g++` e com `CC=clang CXX=clang++`. Usei novamente o SDL2 2.32.4 do host e as árvores CMake de GCC e Clang separadas.

## Mudanças e escopo

- `ps3kit/libs/spurs/cellFiber.c`, `fiber_aarch64.S` e `ps3kit/tests/fiber_switch/{CMakeLists.txt,main.c}`. Troca cooperativa AAPCS64 em assembly próprio, MIT, com pilha alinhada em 16 bytes, x19–x30, d8–d15, FPCR e FPSR preservados. x18 fica sob controle da plataforma. A troca permanece na mesma thread e usa uma estrutura distinta do `ucontext_t` entregue por sinais. A fixture Android também exercita a restauração do arredondamento após yield e retorno.
- `ps3kit/runtime/platform/win32_compat.c` e `tests/test_win32_compat.c` nesse diretório. Usa a espera monotônica de Bionic, mantém o cancelamento e rearme sob mutex e acrescenta um teste com espera concorrente. Afinidade usa `sched_setaffinity` por TID, lê a máscara anterior da tarefa e propaga falha do kernel. `host_pin.c` conserva a política POSIX existente. O layout ARM64 para sinais compilou com os headers Bionic. O comportamento do sinal e do escalonador ainda requer execução no alvo.
- `ps3kit/libs/spurs/zp_pool.inc`. Restringe a diretiva de link de `Synchronization.lib` ao caminho Windows.
- `ps3kit/runtime/spu/spu_channels.c` e `tests/test_spu_dma_fast.c` no mesmo diretório. Os caminhos SSE ficam sob guardas de ISA. A alternativa compara e copia as linhas do MFC completas de 128 bytes com `memcmp` e `memmove`, mantendo os mesmos bloqueios e pontos de publicação. O diagnóstico SMC usa a unidade de ticks do relógio do host. O teste de DMA usa o shim de temporização no Android.
- `ps3kit/runtime/memory/vm.h`. A publicação do cache do tamanho de página passou a ser atômica. `mprotect` e a guarda da pilha já usam a granularidade do host. O alinhamento ELF foi conferido em ambas as variantes, mas proteção e comportamento real com páginas de 16 KiB continuam pendentes.
- `ps3kit/CMakeLists.txt`, `ps3kit/tests/android/CMakeLists.txt`, `ps3kit/scripts/android/{build.sh,verify.py,run-adb.sh}`, `.github/workflows/android-arm64.yml` e `docs/CLOUD_BUILD_PLAN.md`. Integração de compilação cruzada, geração de fixtures, auditoria ELF, execução via ADB e recomendações Cloud.

## Verificação no aparelho

Com depuração USB autorizada no Android 15 ou superior, execute no host que tem acesso ADB:

```sh
ps3kit/scripts/android/run-adb.sh /tmp/ps3kit-stage/arm64-api35-page16/artifacts
```

O runner registra ABI, nível de API e tamanho de página, executa as fixtures em um diretório temporário próprio e encerra com erro se um teste falhar. Repita em sistemas com páginas de 4 e de 16 KiB. Só depois dos resultados de NEON, DMA, temporização e boot sintético no aparelho faz sentido avançar para superfície Android e Vulkan.
