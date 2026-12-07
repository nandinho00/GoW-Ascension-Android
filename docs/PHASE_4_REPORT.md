# Fase 4 — Checkpoint Vulkan fora da tela

O v0.3 integra as fixtures do backend Vulkan do RSX ao aplicativo de diagnóstico. O Linux executou os desenhos e verificou os pixels no lavapipe. No Cloud, o Android compilou e empacotou esses mesmos testes. A execução gráfica do APK no POCO F5 é a próxima validação. O resultado confirmado pelo usuário no aparelho é o lote do v0.2, com 10/10 testes nativos, registrado no [relatório da Fase 3.2](PHASE_3_2_REPORT.md).

## Validação posterior do APK v0.3 no POCO F5

A gravação mostra os dez testes de runtime aprovados e o PASS dos doze testes da interface gráfica, incluindo `depthbounds`. O log exportado documenta a última execução de coerência SPU com 198/198 verificações. Consulte a [separação das evidências e a correção de exportação](PHASE_4_1_REPORT.md).

## Implementação

- `ps3kit/CMakeLists.txt` habilita `PS3RECOMP_RSX_VULKAN` no Android com os cabeçalhos do NDK e exige o glslang compilado para a ABI de destino quando Vulkan está habilitado.
- `ps3kit/libs/video/rsx_vulkan_backend.c` registra IDs da GPU, versão do driver, limites, capacidades, extensões habilitadas e capacidade dos heaps. `vk_load_library` localiza o loader do sistema e obtém `vkGetInstanceProcAddr`. O caminho mantém Vulkan 1.0 como base. Foram reutilizados o interpretador de comandos RSX, o draw engine e os decompiladores de vertex e fragment programs.
- `ps3kit/libs/video/rsx_shader_spirv.cpp` permite exportar módulos para inspeção com `PS3RECOMP_VK_SPIRV_DUMP`. `ps3kit/runtime/host/host_posix.c` usa `--strict` para reprovar readback ausente e sinalizar recursos opcionais indisponíveis.
- `diagnostics/app/src/main/java/com/nandogaming/ascension/diagnostics/MainActivity.java` mantém o lote original de dez testes e oferece botões Vulkan separados. Cada caso executa no supervisor de processos já usado pelo app. O bitmap na interface vem do quadro PPM produzido por readback do RSX. O supervisor diferencia exit, crashes e timeouts, e traduz o código 77 da fixture para UNSUPPORTED. Os resultados continuam no log exportável.
- `ps3kit/scripts/android/build-glslang.sh` fixa glslang 15.1.0, SPIRV-Tools e SPIRV-Headers em revisões do Khronos com SHA-256. A ferramenta usa os pins publicados por glslang. Os arquivos de licença das três dependências acompanham os artefatos e o APK. glslang tem avisos BSD e Apache-2.0 e SPIRV-Tools e SPIRV-Headers usam Apache-2.0, com os avisos detalhados nos textos distribuídos. PS3Kit mantém MIT e SDL2 2.32.10 mantém zlib.
- `.github/workflows/android-arm64.yml` conserva a matriz de fixtures de 4 e 16 KiB. A variante de 16 KiB inclui o Vulkan e empacota o v0.3. Dependências Gradle têm cache e o script repete até três vezes quando identifica HTTP 429.

## Linux

No Cloud x86-64, Mesa lavapipe/llvmpipe 19.1.7 (LLVM), glslang 15.2.0 e a camada `VK_LAYER_KHRONOS_validation` foram usados para rodar dois quadros por caso. O mesmo lote foi repetido com validação de sincronização habilitada. A camada foi carregada e os dois lotes concluíram sem erros Vulkan detectados. `spirv-val --target-env vulkan1.0` aceitou 30 módulos. O host compara RGB exato (tolerância zero, alfa ignorado) nos pontos de referência das imagens sintéticas RGBA8, incluindo valores RGB que verificam o efeito do blend. Os PPM permitem inspecionar o restante do quadro manualmente.

| Resultado | Casos |
| --- | --- |
| 13 PASS | clear, draw, tex, tex-io, shader, depth, mip, rtt, quads, depthtex, mrt, mrt-a, cube |
| 1 UNSUPPORTED | depthbounds, recurso opcional indisponível no lavapipe testado |
| Regressão PS3Kit | 8/8 CTest e boot sintético com 11 marcadores e três flips |

`draw` cobre triângulo e `shader` e `tex-io` cobrem programas traduzidos do RSX. `rtt` testa a reamostragem de um alvo renderizado em passe anterior. As fixtures não isolam stencil, scissor, máscara de canais ou swizzle, nem verificam feedback simultâneo de attachment no mesmo passe.

```sh
# Linux com SDL2, Vulkan, glslang, spirv-tools e camada de validação instalados
cmake -S ps3kit -B build-vk -G Ninja -DPS3RECOMP_BUILD_TESTS=ON -DPS3RECOMP_RSX_VULKAN=ON
cmake --build build-vk --parallel 3
export VK_DRIVER_FILES=/usr/share/vulkan/icd.d/lvp_icd.x86_64.json # ajuste ao manifesto da distribuição
VK_LAYER_ENABLES=VK_VALIDATION_FEATURE_ENABLE_SYNCHRONIZATION_VALIDATION_EXT \
  ps3kit/scripts/vulkan/validate-linux.sh build-vk/ps3recomp_host build-vk/vulkan-validation
ctest --test-dir build-vk --output-on-failure
build-vk/ps3recomp_boot_smoke build-vk/smoke/smoke.elf
```

## Android

```sh
PS3KIT_ANDROID_VULKAN=1 ps3kit/scripts/android/build.sh "$PWD/out/native" 16
diagnostics/build-apk.sh "$PWD/out/diagnostics" "$PWD/out/native/arm64-api35-page16/artifacts"
```

O build Cloud usou NDK r28c (28.2.13676358), API 35, SDL2 2.32.10, Gradle 8.9, AGP 8.7.3 e Build Tools 35.0.0. O `llvm-readelf` confirmou AArch64 e LOAD `0x4000` no host Vulkan e nas dez fixtures, com bibliotecas públicas do Android em `DT_NEEDED`. Vulkan é carregado dinamicamente. A verificação do APK confirmou ARM64-v8a, versão 0.3, assinatura de debug v2, alinhamento de 16 KiB e os 13 ELF (dez fixtures, host gráfico, supervisor e JNI). O SHA-256 do APK local é `1317ccdfa583a63f161db65f3676156e01675cb2ecc749420a32969131dfc4c7`. O CI usa sua própria chave de debug. Para trocar de certificado entre instalações, exporte os logs antes de desinstalar.

O diagnóstico usa readback de 1280×720 exibido na interface. O APK v0.3 ainda precisa confirmar inicialização do loader, dispositivo, fila, alocação, execução de shaders e readback real no Adreno 725. Também estão pendentes execução em páginas de 16 KiB e validação Windows. A validação de WSI deve cobrir a superfície Android, swapchain, filas e semáforos de apresentação, rotação, pausa e retomada, destruição e recriação, além do alvo interno de 780×360. A próxima decisão de implementação é verificar se a propriedade da janela SDL2 funciona dentro da Activity. A alternativa é fornecer `ANativeWindow` obtida de uma Surface controlada pela Activity ao mesmo backend. Esses caminhos precisam compartilhar a origem de `vkGetInstanceProcAddr`.

## Drivers e desempenho

Para validar Turnip sem root, avaliar primeiro o [libadrenotools](https://github.com/bylaws/libadrenotools), BSD-2-Clause, que carrega drivers ARM64 no processo em Android 9+. A compatibilidade depende da ABI, dos namespaces do linker, das dependências de usuário e da interface KGSL exposta pelo kernel da ROM. Um ZIP de driver Mesa desktop não é intercambiável com um pacote Turnip criado para Android/KGSL. Uma futura importação deve manter os arquivos em armazenamento privado e exigir revisão de origem e licenças. A seleção deve acontecer antes de criar a instância, com falha clara e opção de voltar ao driver do sistema. Caches persistentes devem incluir `vendorID`, `deviceID`, `driverVersion`, `pipelineCacheUUID` e a versão da tradução RSX. A importação e o carregamento alternativo ainda precisam ser implementados e testados.

`vk_submit_and_wait` bloqueia a CPU nas transferências, readbacks e outros caminhos do backend. `vkDeviceWaitIdle` é usado em pontos de ciclo de vida e recriação. Antes de mudar esse comportamento, medir espera no host, compilação de shaders, criação de pipelines, bytes de staging, alocações e transições de attachments. Usar timestamps de GPU somente se a fila reportar suporte. A capacidade dos heaps no v0.3 descreve limites, enquanto uso real, picos de staging e tempos de quadro ainda precisam de instrumentação. Validar dependências e duração de vida de recursos antes de ampliar quadros em voo. As fixtures não estabelecem FPS de jogo.
