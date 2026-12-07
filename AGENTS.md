# Desenvolvimento do porte Android

Use português do Brasil na documentação e na comunicação do projeto. Preserve `main` como referência do upstream e faça o trabalho Android em `android-arm64`. No Codex Cloud, use o checkout existente em `/workspace/GoW-Ascension-Android`. Cada tarefa já tem ambiente isolado. Crie worktree somente se solicitado.

O alvo é ARM64-v8a com Bionic, Vulkan e NEON no POCO F5. Preserve a compilação Windows e a semântica PPU, SPU, DMA e RSX. Mantenha root, Wine, Box64, FEX e geração de quadros fora da arquitetura final.

Use dados sintéticos em testes e CI. Mantenha imagens de disco, EBOOT, fontes derivadas do jogo, capturas com dados do jogo e chaves fora do Git, dos caches compartilhados e dos artefatos públicos. Registre origem, revisão e licença de qualquer trecho externo antes de reutilizá-lo. Consulte [o inventário de licenças](licenses/README.md).

Antes de mudar o runtime, reproduza a falha na menor fixture disponível e execute a verificação da plataforma afetada. Ao relatar resultados, indique o comando, a revisão, a plataforma e se o teste chegou a executar. Mantenha resultados de build Linux, compilação cruzada, boot sintético e execução no aparelho identificáveis.

- [Auditoria e escolha da base](docs/ANDROID_PORT_AUDIT.md)
- [Roteiro e critérios de aceite](docs/ANDROID_PORT_ROADMAP.md)
- [Compatibilidade ARM64 e Bionic](docs/ARM64_COMPATIBILITY.md)
- [Plano Vulkan](docs/VULKAN_BACKEND_PLAN.md)
- [Build no Codex Cloud e GitHub Actions](docs/CLOUD_BUILD_PLAN.md)
