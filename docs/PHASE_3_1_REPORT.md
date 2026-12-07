# Fase 3.1 — Ascension Runtime Test

APK de diagnóstico nativo ARM64 para Android 15 e 16, com o pacote `com.nandogaming.ascension.diagnostics`. A base usada para os testes foi o commit `869024979e7a8767e37887527dc0d4279f169eeb` da Fase 3. O APK inclui somente executáveis diagnósticos, a fixture PPU sintética e avisos de licença.

## Instalação e uso

Abra o APK assinado no Android e instale pelo instalador do sistema. Na tela do **Ascension Runtime Test**, selecione **Executar todos os testes** ou o nome da fixture desejada. O app mostra modelo, versão do Android, ABI, núcleos disponíveis, RAM, tamanho real de página e os dados Vulkan disponíveis no driver do sistema. A saída é exibida à medida que cada processo a libera. O log completo do lote pode ser exportado ou compartilhado após a execução. Em logs grandes, a área de saída e a área de transferência mostram trechos para limitar o volume de dados enviado à interface.

As fixtures disponíveis são `ps3recomp_boot_smoke`, `fiber_switch`, `sync_stress`, `test_win32_compat`, `test_spu_sdcrz`, `test_spu_int_neon`, `test_spu_float_neon`, `test_spu_shufb`, `test_spu_dma_fast` e `test_spu_coherency`.

## Build reproduzível

Ferramentas verificadas no Linux x86-64:

| Componente | Versão |
| --- | --- |
| Gradle Wrapper | 8.9, com SHA-256 fixado em `gradle-wrapper.properties` |
| Android Gradle Plugin | 8.7.3 |
| JDK usado no Cloud | OpenJDK 21.0.13, bytecode Java 17 |
| Android SDK | plataforma 35, Build Tools 35.0.0 e Command-line Tools 12.0 |
| NDK | r28c, revisão 28.2.13676358 |
| ABI e API mínima/alvo | ARM64-v8a, API 35 |

Em um host com JDK 21, SDK e NDK configurados conforme a tabela, execute a partir da raiz:

```sh
export ANDROID_HOME=/caminho/para/android-sdk
diagnostics/build-apk.sh /tmp/ascension-diagnostics
```

O script padrão reconstrói as fixtures pelo pipeline da Fase 3 com alinhamento de 16 KiB. Para reutilizar o diretório `artifacts` da variante de 16 KiB construída na Fase 3, passe esse diretório como segundo argumento. A saída é `ascension-runtime-test-arm64-debug.apk`, com assinatura de desenvolvimento. O SHA-256 do APK validado no Cloud foi `755f80aad20a47b3124126b43f7cb619af6e3b4aeb262f3b3ddc39986ec5dbe5`.

## Isolamento e evidência

- O empacotamento solicita que o instalador extraia as bibliotecas nativas. Os dez ELF PIE são incluídos com nomes `libdiag_*.so` e executados a partir de `nativeLibraryDir`. A pasta gravável de cada teste contém somente os seus dados temporários, como `smoke.elf`. Os bytes das fixtures foram comparados antes e depois do empacotamento.
- Uma thread de trabalho inicia um supervisor nativo separado. O supervisor inicia a fixture e usa `waitpid` para distinguir saída normal de sinal. O limite padrão é de 120 segundos por teste. A proteção adicional da interface encerra um supervisor que não saiu após 125 segundos. O filho é vinculado ao tempo de vida do supervisor. Falhas de lançamento são mostradas como **ERRO**.
- A consulta JNI usa o tamanho de página efetivo, a máscara de CPUs disponíveis e, quando há uma implementação Vulkan acessível, consulta as propriedades do dispositivo e do driver. O app usa o compartilhamento e o seletor de arquivos do Android somente quando acionados pelo usuário.
- **Confirmado no Cloud:** build com Gradle Wrapper, pacote e APIs corretos, assinatura APK v2, verificação de alinhamento do pacote, ELF ARM64 com segmentos LOAD alinhados a 16 KiB e `extractNativeLibs=true`. Um teste do supervisor em Linux confirmou saída zero, saída não zero, `SIGABRT`, timeout e falha de lançamento.
- **Pendente no alvo:** instalação, execução dos dez testes, confirmação de comportamento em páginas de 4 e 16 KiB, consulta Vulkan no POCO F5 e validação visual. O build e a inspeção ELF não constituem PASS dos testes nativos no celular.
