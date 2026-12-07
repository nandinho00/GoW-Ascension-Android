# Compatibilidade ARM64-v8a e Bionic

## Inventário de CPU

Escopo do inventário: árvore rastreada em `7ee67dd`. Repita a busca abaixo após importar código e também sobre a saída gerada em ambiente privado. Valide o inventário com `compile_commands.json` de ARM64 e inspeção de objetos. Presença textual inclui código condicionado, testes e comentários.

```sh
git grep -nE '(__m128|__m256|_mm_|immintrin|xmmintrin|__cpuid|__rdtsc|_xgetbv|msse|mavx|mfma|/arch:AVX|__x86_64__|_M_X64|_mm_pause|asm[[:space:]]*\()' -- ascension ps3kit
git grep -nE '(__ARM_NEON|__aarch64__|arm_neon|_M_ARM64)' -- ascension ps3kit
```

| Área e caminhos | Evidência e trabalho ARM64 |
| --- | --- |
| Flags em `ascension/CMakeLists.txt`, `ps3kit/CMakeLists.txt`, `ps3kit/templates/project/CMakeLists.txt` | SSE4.1, FMA3, AVX2, `ASCENSION_SPU_AVX2`, `ASCENSION_PPU_AVX2`, `ASCENSION_SPU_FMA` e `ASCENSION_SPU_CODEGEN2`. Isole as opções x86 por ISA e compilador. Preserve os defaults Windows. Compile Android sem `-march=native` e sem contração FP automática até obter paridade |
| SPU em `spu_helpers.h`, `spu_context.h`, `spu_stask.inc`, `spu_smc_stub.h`, `spu_lockstep.c` sob `ps3kit/runtime/spu/` | Helpers SSE/NEON coexistem com referências escalares. Revise layout do `u128`, transmissão entre funções, alinhamento, shifts e modo xfloat. `spu_shufb` usa seleção de tabela e constantes especiais. Preserve ordem dos bytes e compare com o escalar antes de ampliar `vqtbl2q_u8`, `vbslq_u8` e NEON FP |
| DMA e overlays em `ps3kit/runtime/spu/spu_dma.h`, `spu_channels.c`, `spu_coherency.c` | `spu_dma_copy`, `spu_ll_copy128`, `spu_ll_eq128` e o scanner de fragmentos com `spu_cpu_has_avx2`. Comece com `memcpy`/comparação escalar nos trechos permitidos pelo protocolo. Teste dois vetores NEON de 128 bits para substituir lotes de 256 bits só se o perfil justificar. Preserve invalidação e semântica de reserva |
| PPU em `ps3kit/runtime/ppu/ppu_vmx.h`, `ppu_sysprx.cpp`, `ps3kit/tools/ppu_lifter.py` | VMX, caminhos rápidos e pressupostos de compilação. Traduza permutas e saturação com testes de borda. Preserve lane 0 da ISA convidada, carry/overflow, arredondamento e máscaras. Revise endereçamento em `ppu_loader.cpp` |
| Temporização e afinidade em `ps3kit/runtime/platform/host_pin.c`, `ps3kit/runtime/syscalls/sys_timer.c`, `ascension/host/spu/spu_fnrec.c`, `ascension/tools/gen_ld_recorder.py`, `ps3kit/libs/video/rsx_ld_recorder.h` | Isole ciclos x86, `pause` e diagnóstico. Use relógio monotônico para tempo transcorrido e relógio de CPU para diagnóstico, com unidades explícitas. Faça afinidade opcional e respeite cpusets |
| Gráficos, mídia e testes | `ps3kit/libs/video/rsx_live_draw.c`, `rsx_vertex_compact.c`, `rsx_tex_decode.h`, `libs/codec/stb_image.h`, `third_party/at3_standalone/atrac3plusdsp.cpp`. Avalie fallback escalar e NEON existentes. Não habilite opções x86 para contornar testes. Revise testes SSE puros e os oráculos separadamente |

## DMA, endian e concorrência

`mfc_submit`, `mfc_do_transfer_real`, `mfc_run_list` e `mfc_list_stall_ack` em `spu_dma.h` encadeiam transferências LS/EA, listas e tags. `spu_mfc_atomic` em `spu_channels.c` trata reservas, incluindo GETLLAR/PUTLLC/PUTLLUC. A reserva convidada de 128 bytes exige protocolo sobre a linha inteira. Uma operação atômica de 128 bits no host cobre 16 bytes e não implementa essa semântica. Preserve as versões, a invalidação por escrita concorrente, a visibilidade antes de publicar conclusão de tag e a ordem entre DMA, stalls, SPURS e observadores RSX.

No ARM, documente o par release/acquire do produtor e consumidor para cada publicação, lock e fila. Preserve barreiras de memória convidada, incluindo `sync`, `lwsync` e `eieio`, sem deduzir a ordem a partir do comportamento x86. Verifique PPU e SPU concorrentes na mesma linha, perda de reserva, finalização de tags, DMA não alinhado, tail, troca big-endian do payload apropriado, máscaras e rejeição de endereços inválidos. Compare com padrões de bytes conhecidos e traces sem endereços absolutos do host. Mantenha clocks monotônicos separados de tempos convidados.

## APIs de plataforma

| Evidência | Caminho proposto |
| --- | --- |
| `cellSpurs.c::spurs_pm_worker` chama `QueryThreadCycleTime` | Abstrair diagnóstico com `clock_gettime(CLOCK_THREAD_CPUTIME_ID)`. Tempo de CPU e ciclos têm unidades distintas |
| `cellSpurs.c::spurs_kernel_thread` e `zp_pool.inc::zp_start` chamam `CreateWaitableTimerExW` com `TIMER_ALL_ACCESS` | Timers monotônicos por deadline. Avaliar `pthread_cond_timedwait` com relógio configurado ou `timerfd` conforme o contrato de wake/cancel/rearm |
| `zp_pool.inc::zp_ms_since_creation` usa `GetProcessTimes`. `zp_start` usa `GetProcessAffinityMask` | Registrar origem monotônica local para telemetria. Consultar `sched_getaffinity` onde disponível e aplicar fallback conservador |
| `ps3kit/runtime/platform/win32_compat.c` e `.h` | Aproveitar shims de locks, waits e eventos. Verificar wake múltiplo, reset manual/automático, join, espera sem perda e compatibilidade Bionic em nível de API selecionado |
| `ps3kit/libs/spurs/cellFiber.c` usa `makecontext`/`swapcontext` no POSIX | Validar símbolos no sysroot Bionic. Planejar troca de contexto AArch64 com ABI AAPCS64, alinhamento de pilha e registradores preservados, ou biblioteca licenciada verificada. Rodar `ps3kit/tests/fiber_switch` |
| Carga/memória, janela e caminhos do host | Revisar `win32_compat.c`, `ppu_loader.cpp`, `rsx_vulkan_backend.c` e `ascension/launcher/app/native.py`. Testar `mmap`/`mprotect`, page size via `sysconf`, ambientes de 4 e 16 KiB, ciclo de vida Activity/`ANativeWindow`, armazenamento interno e importação por SAF |

## Validação e otimização de jobs

Comece pelos testes existentes `test_spu_int_neon.c`, `test_spu_float_neon.c`, `test_spu_shufb.c`, `test_spu_dma_fast.c` e `test_spu_coherency.c` em `ps3kit/runtime/spu/tests/`. Integre os alvos faltantes ao runner quando implementar o porte. Use escalar como referência para inteiro e compare bits e flags para xfloat, inclusive zeros, sinais, overflow e valores estendidos. Use testes repetidos de SPURS, sync e MFC antes de otimizar.

Meça ciclos ou tempo por job, volume LS↔EA, contenção e esperas do scheduler. Skinning, culling, transformação de vértices e conversão de buffers são candidatos condicionais a perfis. Só adote kernel NEON novo quando reproduzir saídas observáveis, efeitos DMA e ordem de conclusão. Preserve fallback AOT e compare o ganho em combate e após aquecimento.
