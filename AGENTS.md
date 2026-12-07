# Forge - MTG Rules Engine

Open-source Magic: The Gathering game client. Java 17+, Maven, libGDX.

This is a fork of Card-Forge/forge. We largely do searching and seam-style changes unless specified otherwise.

This file is the only agent guidance in the repository; do not add `CLAUDE.md` or a symlink to it.

## Git Setup

```
origin   → https://github.com/delebedev/forge.git (fork)
upstream → https://github.com/Card-Forge/forge.git (public, original)
```

## Modules

- **forge-core/** — card definitions, mana system
- **forge-game/** — rules engine, game state, turns, phases, stack
- **forge-ai/** — AI logic
- **forge-gui/** — shared GUI resources
- **forge-gui-desktop/** — Swing+libGDX client

## Key Directories

- `forge-gui/res/cardsfolder/` — Card scripts (~32k cards, a-z subdirs)
- `forge-gui/res/editions/` — Set definitions
- `forge-game/src/main/java/forge/game/` — Core rules engine

## Build & Run

Never use bare `mvn` (hits JDK 25): set `JAVA_HOME` to a JDK 17 or 21.

Build the desktop JAR:
```
mvn -pl forge-gui-desktop package -am -DskipTests -Dcheckstyle.skip=true -Denforcer.skip=true
```

Run the desktop client (must run from `forge-gui/` dir for resources path):
```
cd forge-gui
java -Xmx4096m -jar ../forge-gui-desktop/target/forge-gui-desktop-*-jar-with-dependencies.jar
```

## PR Policy

- Branch + PR for all changes. Never commit to master or `stable` directly.
- One PR per logical change - don't batch unrelated patches.
- Commit messages: no references to downstream consumers, client protocols, or proprietary software. Frame as generic engine improvements.
- Upstream PRs to Card-Forge/forge require explicit approval. Don't open without asking. The commit body, `PATCHES.md` and the fork PR body carry what an upstream PR would need.
- Update `PATCHES.md` when adding or removing fork-local patches.
- Fork-local patches: open a PR against the fork's `stable` branch with the `PATCHES.md` entry and a test that fails without the patch. A small fix for a fault that ends or blocks a game needs no further approval; ask first when a patch changes a rules reading that is in doubt, an interface, or more than the fault.
- Merge into `stable` with a merge commit, never squash or rebase: consumers pin the PR's head commit, and it must stay in `stable`'s history. Consuming submodules pin that head (or the merge commit) and rebuild their local Forge jars.

## Testing

A fork patch comes with a test; run it on the patch and on its base. Tests live in `*/src/test/java/`. Use JDK 21 and a Maven repository local to the checkout:

```
JAVA_HOME=~/.sdkman/candidates/java/21.0.10-tem mvn -pl forge-gui-desktop -am test \
  -Dtest=<TestClass> -Dsurefire.failIfNoSpecifiedTests=false \
  -Dcheckstyle.skip=true -Denforcer.skip=true -Dmaven.repo.local=$PWD/.m2-local
```

Key test classes:
- `AITest` subclasses under `forge-gui-desktop/src/test/java/forge/` - board scenarios with a real game
- `GameSimulationTest` - AI game simulations
- `BaseGameSimulationTest` - Rule scenario harness
- `ComprehensiveRulesSection*` - MTG rules compliance

## Card Scripting DSL

Cards are defined in `forge-gui/res/cardsfolder/` (~32k cards). Text-based DSL:

```
Name:Abrupt Decay
ManaCost:B G
Types:Instant
R:Event$ Counter | ValidCard$ Card.Self | ValidSA$ Spell | Layer$ CantHappen | ...
A:SP$ Destroy | ValidTgts$ Permanent.nonLand+cmcLE3 | TgtPrompt$ Select target...
Oracle:This spell can't be countered.\nDestroy target nonland permanent...
```

- `A:` = Ability (SP$ = spell ability, AB$ = activated)
- `R:` = Replacement effect
- `S:` = Static ability
- `T:` = Triggered ability
- `K:` = Keyword

## Resources

- Upstream: https://github.com/Card-Forge/forge
- Wiki: https://github.com/Card-Forge/forge/wiki
