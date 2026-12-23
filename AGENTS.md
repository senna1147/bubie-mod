# Bubie: instruções para qualquer agente

Este é o **único** arquivo de instruções do Bubie. Vale para Claude, DeepSeek, Antigravity, Gemini, Cursor ou
qualquer outro. `CLAUDE.md` e `GEMINI.md` só apontam para cá. Não crie outro arquivo de regras, nem pasta
`.agent/`, `.cursor/` ou "brain" com instruções próprias: se uma regra nova surgir, ela entra **aqui**.

## Onde fica cada coisa

O GitHub é a fonte da verdade. Na máquina, tudo do Bubie fica em `~/www`.

| Repositório | Pasta local | O que é |
|---|---|---|
| `yay99857/bubie-mod` (público) | `~/www/bubie-mod` | O mod. **Este repositório** |
| `yay99857/bubie-private` (privado) | `~/www/bubie-mod/docs/private` | Estratégia, roadmap, outreach, specs antigas. Ignorado pelo git do mod |
| `yay99857/bubie-pack` (público) | `~/www/bubie-pack` | O modpack Bubie Pack (CurseForge `1801989`) |

- `~/minecraft-repos/bubie-mod` e `~/minecraft-repos/bubie-pack` são cópias antigas. **Não edite.** Se um doc
  antigo mandar trabalhar lá, ignore e use `~/www`.
- O site bubie.gg (`~/www/bubie`, com `frontend/` e `backend/`) é outro projeto, com o próprio `AGENTS.md`.
  O mod só copia de lá a aparência e a paleta do mascote.

## Branches

| Branch | Minecraft | Loader | JDK |
|---|---|---|---|
| `main` | 1.21.1 | NeoForge 21.1.x | 21 |
| `mc-26.3` | 26.3 | NeoForge | 25 |
| `forge-1.20.1` | 1.20.1 | Forge | 17 |

Tudo começa na `main`. As outras duas recebem port **só em marcos** (`X.Y.0`) ou em hotfix de crash grave, e de uma
vez: todas as mudanças desde o último port numa rodada só. Este arquivo deve existir igual nas três branches.

Na 1.20.1 as APIs mudam: rede com `SimpleChannel` (não `CustomPacketPayload`/`StreamCodec`), `BlockPathTypes`
(não `PathType`), `GameTestHelper.getBlockEntity(pos)` com 1 argumento, e `SimpleContainer` sem `getItems()`.

## Regras que não se quebram

- **Zero dependência obrigatória.** O Bubie roda 100% em vanilla. Base Blueprint, Jade, FTB Teams, FTB Chunks e FE
  são sempre opcionais, nunca `requiredDependency` no CurseForge.
- **Arquitetura:** `GoalSelector` + máquina de estados em `JobRunner`. Não migrar para `Brain`/`Behavior`.
- **Performance:** `PerfGameTests` com média abaixo de **150 µs por Bubie por tick**.
- **Traduções:** toda chave nova entra nos **8** arquivos de `src/main/resources/assets/bubie/lang/`
  (`en_us`, `pt_br`, `es_es`, `es_mx`, `es_ar`, `es_cl`, `es_uy`, `es_ve`).
- **Nada privado no repositório público:** `docs/private/` nunca é commitado aqui. IDs internos, números do
  CurseForge, caminhos da máquina e planos de negócio vão para `bubie-private`.
- **Nunca** fazer push, release ou upload no CurseForge/Modrinth sem o dono pedir. Deixe pronto e avise.

## Antes de dizer que terminou

1. `./gradlew build runGameTestServer` passando na branch que você mexeu (com o JDK da tabela).
2. Se mexeu em algo que conversa com outros mods: `tools/prepare-pack-test.sh <server-pack>` e
   `./gradlew runPackGameTest`.
3. Mudou tela? Diga quais telas o dono precisa abrir no jogo. GameTest não pega layout (ex.: botão sobreposto
   na 2.5.0).
4. No relatório: commits, quantos testes passaram e a média do `PerfGameTests`.

## Releases (resumo)

- No máximo **1 release por semana**. Fora disso, só hotfix de crash, perda de item ou save corrompido.
- Funcionalidade nova sai antes como **beta** (`X.Y.0-beta.N`) e vira release depois de 3 dias sem bug relevante.
  O Bubie Pack e os ports só recebem release.
- Um changelog curto por ciclo. Nunca renumerar versão publicada.
- O passo a passo completo (IDs, `gameVersions`, fluxo do Bubie Pack) está em
  `docs/private/RELEASE-STRATEGY.md`.

## Como trabalhar

- Conclusões de outro agente (handoff, spec, nota antiga) são hipóteses: confira no código e nos testes antes de
  seguir. Specs de versão antigas, como `docs/private/DEEPSEEK-SPEC-2.3.0.md`, são histórico, não regra.
- Mais de um agente pode usar esta pasta. Antes de commitar, confira se não está levando mudança que não é sua.
- Código, comentários e commits em inglês. Textos para o jogador e docs do usuário (README, CURSEFORGE.md) em
  português, com as traduções nos arquivos de lang.
- Ideia, plano ou spec nova: em `docs/private/`, não num arquivo de instruções novo.

## Comandos

| Comando | O que faz |
|---|---|
| `./gradlew build` | Gera `build/libs/bubie-<loader>-<minecraft>-<versão>.jar` |
| `./gradlew runClient` | Abre o jogo com o mod |
| `./gradlew runGameTestServer` | Roda os GameTests (`src/main/java/com/bubie/gametest/`) |
| `tools/prepare-pack-test.sh` + `./gradlew runPackGameTest` | Os mesmos testes com os mods do Bubie Pack |
| `python tools/gen_textures.py` | Gera as texturas |
