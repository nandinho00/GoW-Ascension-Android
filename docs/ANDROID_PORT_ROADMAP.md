# Roteiro do porte Android ARM64

Alvo: POCO F5, Snapdragon 7+ Gen 2, Adreno 725, 12 GB, Android 15/16, Qualcomm e Turnip conforme suporte comprovado. Resolução inicial 780×360. Meta de 30 FPS com tempo de jogo integral, áudio sincronizado e sem geração de quadros.

| Fase | Entrega | Critério de aceite |
| --- | --- | --- |
| 1. Auditoria | Baseline rastreável, inventário de ISA, licenças e bloqueios | Documentos em português em `android-arm64`, com revisões externas e resultado real do build. `main` no SHA original |
| 2. Runtime Linux | Corrigir shims SPURS e link dos testes, corrigir driver de conformidade PPU | Build GCC/Clang, `ctest --output-on-failure` com testes executados e zero falhas, boot sintético com saída esperada. Build Windows de referência preservado |
| 3. NDK e Bionic | ELF ARM64 de fixtures, ABI de fibras, memória, DMA e temporização | Build a partir de checkout limpo. Inspeção de arquitetura, alinhamento 16 KiB e dependências. Boot sintético no Android 15/16 e testes de vetores/concorrência completos no dispositivo |
| 4. Vulkan | Render offscreen, shader real, janela Android e tratamento de ciclo de vida | Imagens sintéticas dentro da tolerância do teste, zero erros de validação na suíte, 20 ciclos de pausa/retomada. Validar Qualcomm primeiro e repetir em Turnip quando integrado |
| 5. Integração privada | Lift com entradas privadas, shell Android, input, saves e mídia | Abertura, menu, carga de save, input, áudio/cinemática e um trecho de combate. Testar save/load repetido e a retomada sem corrupção. Relatório local por revisão e versão do disco |
| 6. Otimização e teste térmico | Perfis CPU/GPU, equivalência de kernels e versão de avaliação | Repetir três sessões por driver disponível conforme protocolo abaixo. Registrar diffs funcionais, tempos, memória, clocks e temperaturas por sessão |

## Protocolo de performance

Selecione e versionize a descrição de três trajetos com save e roteiro de input privados: início com streaming, combate com muitos jobs e cena pesada de efeitos/transparência. Faça uma sessão fria para medir shaders iniciais e uma série com cache quente de pelo menos 20 minutos por execução. Use condições de energia, temperatura inicial e taxa do display comparáveis. Guarde revisão do app, Android, driver, hash do roteiro, configurações, tempo da simulação e duração real.

- **Quadros.** Meta inicial de média entre 29,5 e 30,5 FPS na série estável, p95 de intervalo apresentado até 34 ms e p99 até 50 ms. Registre frames acima de 66,7 ms, carregamentos e pausas à parte e reporte os dados brutos. Se a captura afetar o resultado, repita com telemetria mínima.
- **Velocidade.** Comparar tempo convidado com relógio monotônico e com o cenário de referência. Aceite desvio máximo inicial de 1% no trecho contínuo e nenhum ajuste artificial de velocidade para mascarar atraso.
- **CPU.** Meça p95 de PPU, fila SPURS, espera de tags, trocas de contexto, DMA e tempo de compilação de shaders. Compare escalas de 2–6 workers e deixe a afinidade padrão do sistema como controle. Aceite otimizações sem divergência nas fixtures.
- **GPU.** Correlacione timestamps de passes e apresentação com uploads, bandwidth, render targets e cache. Meça com e sem captura para isolar interferência. Documente os recursos Vulkan por driver.
- **Memória e temperatura.** Use Perfetto e `dumpsys meminfo` para PSS, memória gráfica quando disponível e perda de desempenho após aquecimento. Orçamento provisório de até 4 GiB de PSS em jogo estável, sem crescimento contínuo e sem encerramento pelo sistema. Reavalie com dados do primeiro boot privado.

A queda de desempenho que o usuário observou com ArmSX3 motiva a investigação, mas não fornece uma previsão quantitativa para esta arquitetura. Compare ganhos por subsistema. Preserve os resultados de x86 Windows em smoke e verificação de build quando portar o código comum.
