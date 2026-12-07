# Fase 2 — Portabilidade Linux do PS3Kit

A base da fase foi `056a100`, na branch `android-arm64`. O build padrão do PS3Kit e a suíte CTest passaram em Linux x86-64 com GCC 14.2 e Clang 19.1.7. Foram usados apenas dados sintéticos. O ponto de partida reproduziu os erros de APIs Win32 em `cellSpurs.c` e `zp_pool.inc`. Depois de resolvê-los, apareceram dependências adicionais de linkedição nas fixtures, no host sem janela e no boot PPU.

## Arquivos modificados

| Área | Arquivos | Mudança |
| --- | --- | --- |
| Agendamento SPURS | `ps3kit/libs/spurs/cellSpurs.c`, `zp_pool.inc` e `zp_runbody.inc` nesse diretório | Amostra de CPU por thread, temporizadores e seleção do número de workers compatíveis com POSIX. No Linux, o diagnóstico A/B conta tempo monotônico a partir do início da thread de controle |
| Plataforma | `ps3kit/runtime/platform/win32_compat.c`, `win32_compat.h`, `host_pin.c` e `tests/test_win32_compat.c` nesse diretório | Uso de relógio de CPU em nanossegundos, contagem de CPUs pelo cpuset Linux e registro do ID da PPU principal sem alterar sua afinidade. Timer POSIX com o mesmo objeto de espera, rearme e cancelamento sob mutex |
| Integração gráfica | `ps3kit/libs/video/cellGcmSys.c`, `ps3kit/libs/video/rsx_live_draw.c` | Uso dos shims de temporização e declarações MSVC na camada GCM. O caminho sem D3D12 passa a declarar a indisponibilidade das otimizações exclusivas do backend Windows, mantendo o processamento normal do FIFO |
| Boot PPU | `ps3kit/runtime/ppu/ppu_fs.cpp`, `ppu_hle.cpp` e `ppu_loader.cpp` nesse diretório | Corrige o conflito das macros VM com declarações C, importa o shim de SRWLOCK e limita o diagnóstico de lock-line à implementação que fornece seus contadores |
| Runtime SPU | `ps3kit/runtime/spu/spu_channels.c`, `spurs_policy.c` no mesmo diretório | Binding opcional do gravador em hosts POSIX, diagnóstico de endereço sem o símbolo PE `__ImageBase` e alinhamento de 64 bytes com `_Alignas` fora de MSVC |
| Fixtures e ferramentas | `ps3kit/CMakeLists.txt`, `ps3kit/tools/test_ppu_lift.py`, `test_spu_sdcrz.py` e `test_spurs_taskset_size.py` em `ps3kit/tools/`, `ps3kit/tests/test_spu_fnms_zero_extended.c`, `ps3kit/runtime/spu/tests/test_spu_sdcrz.c`, `ps3kit/tests/fiber_switch/CMakeLists.txt`, `ps3kit/tests/fiber_switch/main.c`, `ps3kit/libs/codec/tests/test_vdec_decode.c` | O driver PPU sintético declara a variante mutável de `vm_base`. FNMS usa registro sintético vazio no interpretador e executa o código AOT gerado separadamente. SDCRZ usa o runtime, e a fixture de tamanho do taskset usa flags de evento reais e verifica IDs distintos. As fixtures de fibra e vídeo ganharam as dependências de guest stores que faltavam |
| Documentação | `README.md`, `docs/PHASE_2_REPORT.md` | Atualiza a etapa do porte e registra resultados e comandos |

No Windows, o timer de alta resolução continua sendo criado por `CreateWaitableTimerExW` com `TIMER_ALL_ACCESS`, `QueryThreadCycleTime` continua fornecendo **ciclos**, e `GetProcessAffinityMask` e `GetProcessTimes` continuam no caminho original. Em POSIX, o agendamento usa o timer de espera existente com prazo monotônico. Rearmar limpa o sinal anterior. Cancelar desarma o prazo e acorda os waiters para recalcularem a espera, preservando um sinal já adquirido pelo relógio. O caminho glibc a partir de 2.30 usa `pthread_cond_clockwait`. Os demais usam a conversão existente para `CLOCK_REALTIME`. O relógio de CPU em nanossegundos fica em um contador distinto do contador de ciclos Windows. Não foram alteradas as regras de DMA, reservas, instruções convidadas ou o backend Vulkan.

## Comandos de verificação

No Cloud, usei CMake 3.31.10 e Ninja do venv em `/workspace/.ascension-dev/venv`, SDL2 2.32.4 do prefixo local e Clang do pacote Debian 19.1.7. Em uma instalação Linux com `libsdl2-dev` no prefixo padrão, use:

```sh
export PYTHONDONTWRITEBYTECODE=1
# Execute com GCC primeiro. Para Clang, use CC=clang CXX=clang++ e outro diretório.
export CC=gcc CXX=g++
build=/tmp/ps3kit-phase2-gcc
cmake -S ps3kit -B "$build" -G Ninja -DPS3RECOMP_BUILD_TESTS=ON
cmake --build "$build" --parallel 4
ctest --test-dir "$build" --output-on-failure
(cd "$build" && ./ps3recomp_boot_smoke smoke/smoke.elf)
python3 ps3kit/tools/test_ppu_lift.py
python3 ps3kit/tools/test_spu_disasm_ri10.py

"$CC" -std=gnu17 -Wall -Wextra -I ps3kit/runtime/platform \
  ps3kit/runtime/platform/tests/test_win32_compat.c \
  ps3kit/runtime/platform/win32_compat.c -pthread -ldl -o "$build/win32_compat_test"
"$build/win32_compat_test"
```

Com prefixo SDL2 extraído no Cloud, acrescente ao CMake `-DSDL2_DIR="$sdl/usr/lib/x86_64-linux-gnu/cmake/SDL2"` e defina `CMAKE_C_STANDARD_INCLUDE_DIRECTORIES` e `CMAKE_CXX_STANDARD_INCLUDE_DIRECTORIES` como `$sdl/usr/include;$sdl/usr/include/x86_64-linux-gnu`. Use o Python do venv em `-DPython3_EXECUTABLE` e no teste PPU. Exporte `CC` e `CXX` também para o CTest, pois algumas fixtures invocam os compiladores diretamente.

## Resultados

| Verificação | GCC 14.2 | Clang 19.1.7 |
| --- | --- | --- |
| Build padrão com `PS3RECOMP_BUILD_TESTS=ON` | Passou | Passou |
| CTest completo na configuração padrão | 8/8 passaram | 8/8 passaram |
| Conformidade PPU, geração de 1.202 casos | 1.533 verificações passaram, zero falhas e zero puladas | 1.533 verificações passaram, zero falhas e zero puladas |
| Boot sintético PPU sem janela | Passou | Passou |
| Suíte avulsa `win32_compat` | 348 passaram | 348 passaram |

Os oito testes CTest foram `spurs_task_exit_code_initialize`, `spurs_taskset_size`, `spu_sdcrz`, `spu_fnms_zero_extended`, `sync_stress`, `fiber_switch`, `vdec_stub` e `gcm_reports`. O smoke conferiu 11 marcadores em ordem, três flips, callback de vblank e status 39 em `sys_process_exit`. O teste Python de desassemblagem também conferiu as 29 formas RI10 e a tabela do interpretador.

A configuração padrão testada usa RSX sem janela e decodificador de vídeo por callbacks. Vulkan opcional, FFmpeg opcional, testes avulsos que requerem toolchain convidado, Windows e execução de jogo ficaram fora dessa validação. A compatibilidade Android permanece em investigação.

## Próxima etapa no Android NDK

- Compilar fixtures e biblioteca com Clang do NDK para `arm64-v8a`. Verificar flags x86 no `compile_commands.json` e usar dependências SDL2 da mesma ABI e nível de API. Isolar ferramentas host de bibliotecas do alvo.
- Validar `getcontext`, `makecontext` e `swapcontext` usados por `ps3kit/libs/spurs/cellFiber.c` no sysroot Bionic. A troca cooperativa exige uma implementação própria para o alvo se os símbolos estiverem indisponíveis. Separadamente, conferir os campos ARM64 de `ucontext_t` e as extensões de contexto do tratamento de sinais de `win32_compat.c`.
- Conferir um caminho de espera monotônico nativo em Bionic e repetir os testes de temporizadores, publicação e contenção no aparelho, incluindo cancelamento e rearme concorrentes. Validar o comportamento sob cpusets e a fallback de afinidade.
- `ps3kit/runtime/spu/spu_helpers.h` já contém NEON para inteiros, permutas como `spu_shufb` e FP SPU, além de referências escalares. Compilar as fixtures `test_spu_int_neon.c`, `test_spu_float_neon.c` e `test_spu_shufb.c` em ARM64 e comparar bits, lanes, valores estendidos, NaNs e comportamento de contração FP. Executar DMA/coerência sob ordenação ARM antes de ampliar atalhos SIMD.
- Validar 4 e 16 KiB. Em particular, conferir alinhamento de segmentos ELF, reservas de VM, região de proteção e tradução entre páginas do host e granularidade convidada. Depois, rodar o boot sintético e só então habilitar o backend Vulkan Android.
