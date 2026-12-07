# Fase 4 — Apresentação Vulkan Android e diagnóstico v0.4

## Validação do v0.3 no POCO F5

| Evidência | Resultado |
| --- | --- |
| Gravação, por volta de 00:16 | Lote de runtime com 10 PASS e zero FAIL, TIMEOUT, CRASH, ERRO e UNSUPPORTED. |
| Gravação, de 00:20 até o fim | PASS na interface para clear, draw, tex, shader, depth, mip, rtt, depthtex, mrt, mrt-a, cube e depthbounds. A gravação mostra os quadros produzidos pelos testes. |
| Log exportado | Xiaomi 23049PCD8G, Android 17/API 37, ARM64, página de 4.096 bytes, Adreno 725, Vulkan 1.3.284, driver Qualcomm `0x80320046`. A última execução de coerência SPU registrou 198 PASS, zero falhas e código de saída 0. |

O log exportado do v0.3 contém um único bloco porque `runTests` escrevia o cabeçalho truncando o arquivo a cada lote ou teste individual. As evidências gráficas acima vêm da gravação. As fixtures do v0.3 exibem readback de renderização offscreen. A apresentação Vulkan nativa do v0.4 precisa de uma nova execução no aparelho.

## Apresentação e sincronização

- `PresentationActivity.java` usa `TextureView` para entregar uma `Surface` ao JNI de um processo separado. O JNI adquire uma referência `ANativeWindow`. O backend cria a superfície com `VK_KHR_android_surface`, usa uma fila gráfica com suporte a apresentação e cria uma swapchain FIFO.
- A fixture contínua anima uma limpeza de cor sintética pelo mesmo caminho de clear do backend RSX e transfere o alvo interno de 780 × 360 à swapchain, sem readback. Os 14 testes offscreen, incluindo os dois casos que antes existiam apenas no host, são o caminho para exercitar draws, shaders e pixels.
- O acquire tem espera de até 50 ms. A submissão do blit espera no semáforo de acquire no estágio de transferência, e a fence protege a reutilização do command buffer. A apresentação espera em um semáforo próprio da imagem adquirida. A recriação por `OUT_OF_DATE` ou `SUBOPTIMAL` sincroniza o dispositivo antes de liberar a swapchain anterior. Uma falha terminal interrompe a sessão.
- Pausa, destruição ou mudança de tamanho invalidam a geração do worker. Um único worker finaliza as operações Vulkan e libera a `SurfaceTexture` destruída depois do teardown. A retomada abre uma nova sessão usando a superfície disponível.
- Os indicadores são FPS de apresentações aceitas e tempo médio de CPU por quadro aceito, incluindo esperas da GPU e do acquire. A memória reportada separa tamanhos das alocações Vulkan explícitas e PSS do processo. Os valores Vulkan excluem imagens da swapchain e memória interna do driver. Esse diagnóstico não mede tempo isolado de GPU nem FPS de jogo.

## Diagnósticos e drivers

O arquivo de log fica em armazenamento privado persistente e recebe cabeçalhos datados e novos registros por append. O app oferece lotes de runtime, só gráficos e combinado. O status mais recente por fixture sobrevive à reabertura e cada teste gráfico conserva seu último PNG válido. A exportação ZIP contém o log acumulado e os PNGs disponíveis. A apresentação contínua registra abertura, falha e total aceito ao encerrar. O log do v0.3 usava outro caminho em cache e arquivos apagados pela edição anterior só podem ser recuperados de exportações já existentes.

O backend Android aceita um `PFN_vkGetInstanceProcAddr` externo com duração garantida pelo chamador até o teardown. A origem da tabela de funções vale também para criação da superfície e para a swapchain. O app fornece `NULL` para selecionar o loader do sistema. A importação de ZIP, a integração com libadrenotools, a seleção no app e o teste de Turnip continuam para um checkpoint posterior. Consulte os requisitos de ABI, KGSL e namespace no [relatório anterior](PHASE_4_REPORT.md).

## Verificação reproduzível

O Linux passou novamente em 13 fixtures Vulkan e oito testes CTest. O lavapipe marcou depthbounds como UNSUPPORTED. O caminho compartilhado da swapchain foi exercitado com SDL/X11 sob Xvfb e camada Khronos com validação de sincronização. Durante apresentação contínua da fixture `--shader`, a janela foi redimensionada de 1280 × 720 para 900 × 540. O log confirmou a criação das duas swapchains de quatro imagens. Nenhum erro de validação foi registrado.

```sh
cmake --build build-vk --parallel 3
VK_LAYER_ENABLES=VK_VALIDATION_FEATURE_ENABLE_SYNCHRONIZATION_VALIDATION_EXT \
  ps3kit/scripts/vulkan/validate-linux.sh build-vk/ps3recomp_host build-vk/validation-v04
ctest --test-dir build-vk --output-on-failure
# Com DISPLAY apontando para X11 e o ICD lavapipe selecionado:
VK_INSTANCE_LAYERS=VK_LAYER_KHRONOS_validation \
VK_LAYER_ENABLES=VK_VALIDATION_FEATURE_ENABLE_SYNCHRONIZATION_VALIDATION_EXT \
PS3RECOMP_VK_WINDOW=1 PS3RECOMP_VK_GUEST_PROGRAMS=1 PS3RECOMP_VK_HOLD=5 \
  build-vk/ps3recomp_host --strict --frames=8 --shader
# Redimensionar a janela durante os cinco segundos de apresentação.
PS3KIT_ANDROID_VULKAN=1 ps3kit/scripts/android/build.sh "$PWD/out/native" 16
diagnostics/build-apk.sh "$PWD/out/diagnostics" "$PWD/out/native/arm64-api35-page16/artifacts"
```

A compilação cruzada usou ARM64-v8a, NDK r28c e API 35. O APK foi verificado com assinatura v2, `zipalign -P 16`, e 14 componentes ELF AArch64 alinhados a 16 KiB. A cópia local tem SHA-256 `548113db4d253f6266e11bb40a8f9a08e2ebd5f39307d75814de2f060127d708`. O GitHub Actions usa sua própria chave de debug. Caso o instalador rejeite a atualização por certificado, exporte o diagnóstico antigo antes de trocar a origem do APK.

A superfície Android, retomada, métricas e exportação ZIP do v0.4 aguardam execução no POCO F5. Também faltam a execução em aparelho com páginas de 16 KiB, a validação Windows desta revisão e o teste de drivers importados.

## Reteste do v0.4 e diagnóstico v0.4.1

Os dois ZIPs enviados pelo usuário passaram na verificação de integridade e registram duas rodadas de runtime com 10/10 PASS e duas rodadas offscreen com 14/14 PASS. Todos os lotes terminaram sem falha, crash, timeout ou caso indisponível. O ZIP de diagnóstico inclui os 14 PNGs. Nenhum dos arquivos traz entradas de WSI. O fechamento imediato ao abrir a apresentação foi observado pelo usuário e ainda precisa ser localizado no aparelho.

O v0.4 carregava a biblioteca JNI no inicializador estático da Activity. O primeiro registro persistente do caminho de sucesso aparecia somente depois de `open` retornar. O intervalo sem evidência incluía o carregamento da biblioteca, a criação da Surface, a obtenção da ANativeWindow, as criações Vulkan e a sincronização inicial.

No v0.4.1, a Activity principal anota a tentativa antes do lançamento. A Activity de apresentação registra a criação da tela e da SurfaceTexture e carrega a biblioteca dentro de um bloco que captura erros Java/JNI. O worker passa ao JNI um descritor em modo append para registrar dimensões e formato da ANativeWindow, loader, criação de instância e extensões, superfície, fila gráfica com suporte de apresentação, formatos e capacidades, swapchain, semáforos, fences e primeira apresentação. As escritas nativas passam diretamente ao arquivo para sobreviver ao encerramento do processo. A telemetria de chamadas por quadro se limita ao início da sessão. Códigos de erro Vulkan continuam registrados se houver falha posterior.

A sessão Android termina com erro explícito se as extensões ou os pontos de entrada WSI faltarem. Antes de gravar o blit, o backend verifica as capacidades dos formatos, usa nearest se linear estiver indisponível e valida o índice adquirido da swapchain. As fixtures offscreen mantêm o fluxo existente.

Ao reabrir o app, a Activity principal consulta o histórico de saída do processo `:presentation` e anexa ao log o motivo, o status, o PID e a descrição fornecidos pelo Android. O ZIP também inclui o tombstone nativo mais recente recuperado, quando o Android oferece o arquivo e ele cabe em 1 MiB. Caso a Activity seja encerrada pelo sistema sem um tombstone, o último marco persistido e os metadados de saída ainda podem ajudar no diagnóstico.

A compilação incremental do v0.4.1 confirmou ARM64/API 35, assinatura APK v2 e alinhamento de 16 KiB nos 14 ELF. O SHA-256 da cópia local é `0cc90e95b97e0ce65b613980cc17a0390c0106933d4efe44b6905e2be1ec7b54`. Para isolar a falha no POCO F5, basta abrir a apresentação uma vez, reabrir o app caso feche e usar **Exportar log e quadros (ZIP)**. O reteste da apresentação e a confirmação da causa ainda dependem dessa execução. As baterias de runtime e offscreen do v0.4 já foram registradas.

## Correção do carregamento JNI no v0.4.2

Os ZIPs do v0.4.1 confirmam 10/10 PASS no runtime e 14/14 PASS no RSX offscreen. O tombstone registra que o processo `:presentation` recebeu SIGABRT em `System.loadLibrary`, antes da inicialização Vulkan. O `JNI_OnLoad` incorporado pelo arquivo estático SDL2 chamou `FindClass` com uma exceção pendente por ausência de `org.libsdl.app.SDLActivity`.

A Activity de diagnóstico fornece a superfície por ANativeWindow e possui suas próprias entradas JNI. O script de versão do linker limita os símbolos públicos de `libdiag_presentation.so` às quatro entradas da Activity. O SDL2 permanece vinculado internamente, sem expor sua inicialização ao ART. O verificador do APK rejeita qualquer exportação inesperada dessa biblioteca.

A validação local recompilou somente `diag_presentation` para ARM64. A verificação ELF rejeitou o binário do v0.4.1 com `JNI_OnLoad` exportado e aceitou o novo binário com as quatro entradas JNI e segmentos alinhados a 16 KiB. O APK é gerado apenas pelo GitHub Actions. O teste de apresentação no POCO F5 continua pendente.
