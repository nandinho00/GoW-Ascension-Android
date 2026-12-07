# Fase 3.2 — Validação no POCO F5 e correção da fixture

## Execução no aparelho com o APK anterior

O log exportado do Xiaomi 23049PCD8G (POCO F5) foi lido integralmente. O sistema reportou Android 17/API 37, ARM64-v8a, oito CPUs disponíveis, 11,69 GB de RAM, página de 4.096 bytes, Adreno 725, Vulkan 1.3.284 e driver nativo Qualcomm (versão codificada `0x80320046`).

| Fixture | Resultado no POCO F5 | Duração |
| --- | --- | --- |
| Boot PPU sintético | PASS, 11 marcadores e três flips | 133 ms |
| Fibra | PASS | 27 ms |
| Sincronização | PASS | 5.598 ms |
| Compatibilidade Win32 | FAIL, 350 verificações passaram e seis falharam | 1.014 ms |
| SPU SDCRZ | PASS | 107 ms |
| SPU NEON inteiro | PASS | 511 ms |
| SPU NEON ponto flutuante | PASS | 3.472 ms |
| SPU SHUFB | PASS | 210 ms |
| SPU DMA | PASS | 1.258 ms |
| Coerência SPU | PASS, 195 verificações | 30 ms |

O lote teve nove PASS, um FAIL e zero CRASH, TIMEOUT ou ERRO. O microbenchmark FMA+FM da fixture registrou 26,4 ns no caminho vetorial e 49,2 ns no escalar. A medição cobre somente essa operação sintética.

## Diagnóstico e correção

O APK cria uma pasta sob `cacheDir` para cada processo e já configurava o diretório de trabalho do teste para essa pasta. A fixture antiga ignorava o diretório de trabalho e `TMPDIR` ao passar caminhos absolutos de `/tmp` a `mkstemp` e `CreateDirectoryA`. A existência ou a leitura de `/tmp` é uma condição diferente da possibilidade de criar arquivos nele. Quando o arquivo e o diretório iniciais não são criados, os quatro outros erros decorrem da ausência dos objetos esperados. A tradução existente de `CreateDirectoryA` mapeia `ENOENT` e `ENOTDIR` para `ERROR_PATH_NOT_FOUND`, erros de acesso para `ERROR_ACCESS_DENIED` e `EEXIST` para `ERROR_ALREADY_EXISTS`. Não havia `errno` no log do aparelho, portanto o erro POSIX exato naquela execução permanece desconhecido.

No Linux, injetei `ENOENT` em `mkstemp` e `mkdir` somente para os caminhos antigos de `/tmp/ps3recomp_*`. A fixture anterior voltou a registrar as mesmas seis falhas nas mesmas linhas (350/356). Com a mesma injeção, a fixture atual passou em 358/358 ao usar um `TMPDIR` privado. O ensaio reproduz a falha de caminho e a sequência de asserções. Ele não determina o `errno` do Android.

`diagnostics/app/src/main/java/com/nandogaming/ascension/diagnostics/MainActivity.java` hoje define `TMPDIR` do filho como a pasta individual no cache privado. `ps3kit/runtime/platform/tests/test_win32_compat.c` usa esse valor, com fallback para o diretório de trabalho no Android e `/tmp` em outros hosts POSIX. As asserções originais foram mantidas, foram acrescentadas duas checagens de capacidade dos buffers, e falhas de caminho registram a operação, o caminho, `errno` e `GetLastError()`. As implementações de runtime e a tradução Win32 ficaram intactas.

Os três avisos de contexto SPU vêm da fixture `ps3kit/runtime/spu/tests/test_spu_coherency.c`, que cria três contextos contíguos no heap, registra reservas e chama `spu_coh_forget_range` explicitamente para simular a saída de uma thread. A função usa a mesma mensagem de diagnóstico do runtime nessa simulação. O teste agora também verifica que os três registros sumiram antes do `free`, e continua verificando que o contexto vizinho permanece ativo. O log, por si, não indica um vazamento real nessa execução. Os avisos foram preservados.

## Regressão e artefatos

GCC 14.2 e Clang 19.1.7 no Linux x86-64 completaram o build, 8/8 CTest, o boot sintético, 1.533 verificações PPU, 358 verificações do shim com `TMPDIR` explícito e 198 verificações de coerência em cada compilador. As fixtures temporárias foram limpas. Para reproduzir, use os comandos Linux da [Fase 2](PHASE_2_REPORT.md) e execute o binário do shim com `TMPDIR` apontando para um diretório novo e gravável.

O APK local foi gerado com o Gradle Wrapper 8.9, AGP 8.7.3, Build Tools 35.0.0 e NDK r28c, pelas rotas:

```sh
ps3kit/scripts/android/build.sh /caminho/para/build-arm64 16
diagnostics/build-apk.sh /caminho/para/saida /caminho/para/build-arm64/arm64-api35-page16/artifacts
```

O APK `Ascension-Runtime-Test-v0.2-arm64.apk` (versão Android 2) inclui os dez executáveis, com assinatura v2 e alinhamento ELF de 16 KiB verificados. O SHA-256 do APK local é `54d89c334ec92823bc6cf2f6866c783b4d424b5be22b3935d8dc88eb4303fcd8`. A cópia local tem o mesmo certificado de depuração do APK anterior. O workflow `.github/workflows/android-arm64.yml` também envia o APK como artefato do job de 16 KiB, usando uma chave de depuração do runner. Se o certificado do artefato de CI for diferente, exporte o log antes de desinstalar a versão anterior para instalar essa variante.

## Validação do APK v0.2 no POCO F5

Após repetir o workflow no GitHub Actions, o usuário instalou e executou o APK v0.2 no POCO F5 e informou **10/10 PASS**, com 358/358 verificações do shim Win32 e 198/198 verificações de coerência SPU. O lote terminou com zero FAIL, CRASH e TIMEOUT. O aparelho usou páginas de 4.096 bytes e reportou Adreno 725, Vulkan 1.3.284 e driver Qualcomm. Esses resultados encerram a correção da fixture no aparelho. A execução em aparelho com páginas de 16 KiB e a validação em Windows seguem pendentes.
