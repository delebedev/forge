# Forge fork

Fork of Card-Forge/forge. `stable` is the default branch and the one consumers pin. Everything on top of upstream is a fork-local patch listed in `PATCHES.md`. Work here is mostly reading the engine, or adding a small seam, event field or fix.

This file is the only agent guidance in the repository; do not add `CLAUDE.md` or a symlink to it.

## Where to look

| Question | Read |
|---|---|
| What a card does | `forge-gui/res/cardsfolder/<first letter>/<name_in_snake_case>.txt`; tokens in `forge-gui/res/tokenscripts/` |
| What a script parameter means | `docs/Card-scripting-API/` (`AbilityFactory.md`, `Costs.md`, `Triggers.md`, `Replacements.md`, `Statics.md`, `Targeting.md`, `Restrictions.md`) |
| How an effect resolves (`SP$`, `AB$` or `DB$ <Api>`) | `forge-game/src/main/java/forge/game/ability/ApiType.java`, then `ability/effects/<Api>Effect.java` |
| How the AI plays that effect | `forge-ai/src/main/java/forge/ai/ability/<Api>Ai.java` |
| Triggers, replacement effects, static abilities, costs, keywords | `forge-game/src/main/java/forge/game/{trigger,replacement,staticability,cost,keyword}/` |
| What a player is asked to decide | `forge-game/.../game/player/PlayerController.java` (the abstract class every controller extends); `forge-gui/.../player/PlayerControllerHuman.java` and `HumanCostDecision.java` (human); `forge-ai/.../ai/PlayerControllerAi.java` (AI) |
| What the engine reports as it plays | `forge-game/src/main/java/forge/game/event/` |
| What the fork already changed, and why | `PATCHES.md`; search it before patching a class |
| Whether a card script is well formed | `docs/Development/Card-Script-Linting.md` |

Card script lines: `A:` ability (`SP$` spell, `AB$` activated), `T:` trigger, `R:` replacement effect, `S:` static ability, `K:` keyword, `SVar:` a named sub-ability (`DB$`) or value that other lines reference by name. Follow `Execute$`, `SubAbility$` and `Choices$` to the SVar they name.

```
Name:Abrade
ManaCost:1 R
Types:Instant
A:SP$ Charm | Choices$ DBDmg,DBDestroy
SVar:DBDmg:DB$ DealDamage | ValidTgts$ Creature | NumDmg$ 3 | SpellDescription$ CARDNAME deals 3 damage to target creature.
SVar:DBDestroy:DB$ Destroy | ValidTgts$ Artifact | SpellDescription$ Destroy target artifact.
```

## Commands

Bare `mvn` picks up JDK 25 and fails: set `JAVA_HOME` to a JDK 17 or 21 on every call. Keep the Maven repository local to the checkout (`.m2-local` is ignored by Git).

Run one test class (about 2 minutes):

```
JAVA_HOME=~/.sdkman/candidates/java/21.0.10-tem mvn -pl forge-gui-desktop -am test \
  -Dtest=<TestClass> -Dsurefire.failIfNoSpecifiedTests=false \
  -Dcheckstyle.skip=true -Denforcer.skip=true -Dmaven.repo.local=$PWD/.m2-local
```

Build the desktop JAR, then run it from `forge-gui/` (resources resolve from there):

```
JAVA_HOME=~/.sdkman/candidates/java/21.0.10-tem mvn -pl forge-gui-desktop -am package \
  -DskipTests -Dcheckstyle.skip=true -Denforcer.skip=true -Dmaven.repo.local=$PWD/.m2-local
cd forge-gui && java -Xmx4096m -jar ../forge-gui-desktop/target/forge-gui-desktop-*-jar-with-dependencies.jar
```

CI runs `mvn clean test` on Java 17 and 21 with checkstyle on, which the commands above skip. Before pushing, check what checkstyle fails on:

- unused or redundant imports, tests included;
- in `forge-core`, `forge-game`, `forge-ai` and `forge-gui` main sources (they ship to Android): `Stream.toList()` (use `collect(Collectors.toList())`), an unescaped `}` in a regex, a lookbehind without a maximum length.

A pull request that changes a card script also fails on a linter error in a line it changes.

## Tests

All engine tests live in `forge-gui-desktop/src/test/java/forge/`, whichever module the change is in.

- A rules or AI scenario on a real game: extend `forge.ai.AITest` (`initAndCreateGame()`, `addCard(name, player)`, `findSAWithPrefix(card, prefix)`). Put it under the package of the class it covers, such as `forge/game/combat/`.
- `gamesimulationtests/` is an older scripted-game harness with two users; do not start new tests there.
- A fork patch comes with a test that fails without the patch. Run it on the patch and on its base, and say so in the pull request.

## Changing the fork

- Branch and pull request against `stable` for every change; never commit to `stable` directly. One pull request per logical change.
- Add, edit or remove the `PATCHES.md` entry in the same pull request. An entry names the class or method and what now happens, so the next upstream sync can tell whether the patch is still needed.
- A small fix for a fault that ends or blocks a game needs no further approval. Ask first when a patch changes a rules reading that is in doubt, changes an interface, or does more than fix the fault.
- Prefer the smallest change at the fault. Keep existing constructors and signatures when enriching an event or adding a seam, so upstream code and later syncs still compile.
- Commit messages, comments and pull request text describe a generic engine improvement. Never name downstream consumers, client protocols or proprietary software.
- Merge into `stable` with a merge commit, never squash or rebase: consumers pin the pull request's head commit, and it must stay in `stable`'s history.
- `origin` is this fork; `upstream`, where configured, is Card-Forge/forge. Never open a pull request to Card-Forge/forge without explicit approval. Write the commit body and `PATCHES.md` entry so an upstream pull request could be made from them later.
- Upstream syncs land as pull requests titled `Sync stable through upstream <sha>`. Syncs were squashed in the past, so read the latest sync's sha for how fresh `stable` is; do not infer it from ancestry.
