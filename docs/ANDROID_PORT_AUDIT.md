# Auditoria técnica do porte Android ARM64

## Base recomendada

Use o fork atual de **GoW-Ascension-Recomp** como base. Seu commit `7ee67dd19248b26f66ac3cf936acb445d00d0388` corresponde ao HEAD consultado de `bc160201983/GoW-Ascension-Recomp` e à `main` do fork. Ele traz o runtime completo em `ps3kit/`, sem gitlinks, integração específica do jogo, NEON parcial, um backend Vulkan real e um boot PPU sintético. O histórico local de 11 commits inclui `f4f19dc`, que acrescenta o pool nativo de jobs, e `7ee67dd`, que corrige uma falha de GPU ligada a depth bounds. O build Linux revelou regressões no runtime e ainda precisa ser reparado.

| Árvore inspecionada | Evidência no checkout | Uso recomendado |
| --- | --- | --- |
| GoW-Ascension-Recomp, `7ee67dd` | `ascension/CMakeLists.txt`, `ps3kit/CMakeLists.txt`, `ps3kit/libs/video/rsx_vulkan_backend.c`, `ps3kit/runtime/ppu/tests/boot_main.cpp` | Base do porte e dos testes sintéticos |
| Ascension-R, `02eea90ca525fcf32de20ec29fcdc913912c3ca9` | Gitlink `ps3recomp` obtido em `0bbe3119db7d23aac11477db288be23111e7527d`. `native/spu_edge_simd.h` inclui `immintrin.h`. Há código de jobs em `native/spu_edge_job.c`, skinning em `native/spu_edge_skin.c` e workflows em `.github/workflows/ci.yml`. O `CMakeLists.txt` usa bibliotecas e PGO Windows. | Referência pontual para detectar jobs candidatos a otimização. Avaliar proveniência por arquivo e portar só após teste diferencial |
| OmniPort, `04d4a04275b808296b322bda04a28af2fe36844d` | O Git contém `tools/launcher/gowalaunch.c` e scripts Windows. `BUILD.md` exige `GOWA.elf`, `recompiled/`, `spu/`, `ps3recomp/`, FFmpeg/DXC e Python Windows. Esses insumos e `scripts/gowa.py` estão ausentes na árvore auditada. O documento usa BCUS98232 1.12. | Referência de launcher e empacotamento. Pacotes de release ficaram fora da inspeção |
| RPCS3, `ee50b804ac62483b452daa1e6df80ffed1e72c99` | `rpcs3/Emu/Cell/SPUInterpreter.cpp` e `rpcs3/Emu/RSX/VK/VKGSRender.cpp` localizados. `LICENSE` contém GPLv2. | Referência de comportamento e validação por comparação |
| Daedalus Android, `c09b82fbea4415490b7f19c5053cf7f84d1f9e2f` | `android-launcher/app/build.gradle.kts`, `AndroidManifest.xml` e classes `ro/cobrabm/fexdroid/GameActivity.java`, `GpuDriverManager.java`, `DisplayBridge.java`. `LICENSE` contém GPLv2 e há avisos adicionais. | Referência de integração Android e seleção de driver. A árvore inclui integração FEX |

A comparação de Ascension-R e OmniPort usou os checkouts Git públicos e até oito commits recentes de cada. RPCS3 e Daedalus foram consultados para localizar interfaces e licenças. Não houve builds dessas árvores.

## Caminho do código

- **PPU.** `ascension/scripts/windows/prepare.ps1` parte de um EBOOT.ELF BCES01741 1.00, usa `ascension/meta/EBOOT.imports.json` e aplica premissas da versão, como TOC e limites de código. `ps3kit/tools/ppu_lifter.py` usa `PPULifter.lift_function`, `generate_mid_function_entries`, `emit_header` e `write_source_files`. O C/C++ gerado mantém GPR, FPR, VMX e estado de controle em um contexto convidado. `ps3kit/runtime/ppu/ppu_loader.cpp` e `ppu_hle.cpp` tratam carga e execução com serviços HLE. Chamadas indiretas, TOC, CR/XER, memória big-endian e reservas merecem fixtures próprias.
- **SPU.** O mesmo script extrai imagens, recorta módulos e gera C. `ps3kit/tools/spu_lifter.py` implementa `SPULifter.lift_function`, `emit_header` e `emit_source`. `ps3kit/runtime/spu/spu_channels.c` mantém registries por imagem, resolução de overlays e chamadas indiretas. `spu_interp.c` atende caminhos dinâmicos do próprio runtime. Conte fallbacks por imagem/PC antes de decidir quais caminhos dinâmicos são necessários. O caminho normal do porte deve usar código AOT no host.
- **SPURS.** `ps3kit/libs/spurs/cellSpurs.c` e `zp_pool.inc` agendam workloads e workers. O código nativo de jobs distribuído no binário oficial não acompanha integralmente a fonte. `MANIFEST.md` lista `ascension/host/spu/natives/`, `host/spu/wip/`, `host/comb/` e `host/gpu_edge/` entre as exclusões. `ASCENSION_EXTRA_SPU_SOURCES` aceita fontes privadas. A versão pública precisa manter a execução AOT de referência e demonstrar equivalência antes de substituir jobs.
- **RSX.** `ps3kit/libs/video/rsx_live_draw.c` alimenta `rsx_draw_engine.c`. `rsx_d3d12_backend.c` representa a semântica do caminho Windows. `rsx_vulkan_backend.c` e `rsx_shader_spirv.cpp` já formam a base Vulkan. O [plano Vulkan](VULKAN_BACKEND_PLAN.md) trata tradução, apresentação e custos móveis.
- **Portabilidade.** Os geradores emitem C/C++ adequado para iniciar a compilação cruzada com fixtures sintéticas. O resultado completo depende dos helpers, ABI, shims, bibliotecas e flags de cada TU. O teste PPU gerou 1.202 casos e falhou ao compilar o driver sob GCC. Ainda falta executar o pipeline NDK. O [inventário ARM64](ARM64_COMPATIBILITY.md) lista os pontos a revisar.

## Bloqueios observados

| Verificação | Resultado |
| --- | --- |
| Instalação Python e `pip check` | Dependências resolvidas |
| `ps3kit/tools/test_spu_disasm_ri10.py` | 29 formas RI10 decodificadas. A tabela gerada confere com a versão rastreada |
| CMake do `ps3kit` com GCC 14.2 e SDL2 2.32.4 | Configuração concluída |
| Build padrão de `ps3kit` | Falha em `cellSpurs.c` e `zp_pool.inc`: APIs e constante Win32 faltando no shim POSIX |
| Quatro testes CTest de SPU/SPURS selecionados | 0/4 passaram. Dois falharam no mesmo SPURS, `spu_sdcrz` falhou em `__declspec(align(...))` em `spurs_policy.c`, `spu_fnms_zero_extended` falhou na linkedição em símbolos como `spu_lifted_probe` e `spu_lookup` |
| `ps3kit/tools/test_ppu_lift.py` | Geração concluída. Driver C++ falhou em `vm_base` sob GCC |
| CMake de `ascension` | Interrompeu em `ascension/CMakeLists.txt:73` pela ausência de `ascension/src/recomp/ppu_recomp.h` |
| NDK, APK, Vulkan móvel e gameplay | Não executados. A URL oficial do NDK respondeu HTTP 200 a HEAD |

## Direitos e dependências

`LICENSE`, `ps3kit/LICENSE` e `licenses/README.md` cobrem o código MIT e as exceções. `ascension/launcher/app/unself.py` é GPL-2.0, ATRAC3 do PPSSPP em `ps3kit/third_party/at3_standalone/` é LGPL-2.1, SDL2 é zlib, FFmpeg depende da configuração concreta e Cinzel é OFL. Preserve avisos e cumpra as obrigações de redistribuição da configuração escolhida. MIT no Ascension-R cobre o código licenciado naquele repositório. Arquivos derivados do jogo exigem análise de proveniência própria. As notas do OmniPort excluem explicitamente o lift e o jogo. Considere RPCS3 e Daedalus referências comportamentais e verifique as licenças por arquivo antes de qualquer proposta de reutilização.

O build Windows documentado usa Visual Studio 2022/clang-cl, SDK Windows, CMake/Ninja, Python e dependências de mídia conforme a configuração. Android precisa de NDK/Clang, Bionic, SDL2 ARM64 ou substituição validada, glslang ARM64 e integração Android. FFmpeg é uma etapa de mídia separada. O servidor LAN é externo conforme `ascension/server/README.md`. O dump do disco, o lift derivado e os jobs privados ficam fora da CI pública.
