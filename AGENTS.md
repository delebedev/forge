# Forge fork

Fork of Card-Forge/forge. `stable` is the default branch and the one consumers pin. Everything on top of upstream is a fork-local patch listed in `PATCHES.md`. Work here is mostly reading the engine or fixing a fault in it; read [What belongs in the fork](#what-belongs-in-the-fork) before adding anything.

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

CI runs `mvn clean test` on Java 21, on every pull request update, with checkstyle on, which the commands above skip. Before pushing, check what checkstyle fails on:

- unused or redundant imports, tests included;
- in `forge-core`, `forge-game`, `forge-ai` and `forge-gui` main sources (they ship to Android): `Stream.toList()` (use `collect(Collectors.toList())`), an unescaped `}` in a regex, a lookbehind without a maximum length.

A pull request that changes a card script also fails on a linter error in a line it changes.

## Tests

Tests that play a real game live in `forge-gui-desktop/src/test/java/forge/`, whichever module the change is in. Unit tests may live in their own module, and tests of the human controller live in `forge-gui/src/test/java/forge/player/`.

- A rules or AI scenario on a real game: extend `forge.ai.AITest` (`initAndCreateGame()`, `addCard(name, player)`, `findSAWithPrefix(card, prefix)`). Put it under the package of the class it covers, such as `forge/game/combat/`.
- `gamesimulationtests/` is an older scripted-game harness with two users; do not start new tests there.
- A fix comes with a test that fails without it and reaches the fault by legal play; guards, speed patches and host seams follow "What belongs in the fork". Run the test on the patch and on its base, and say so in the pull request.

## What belongs in the fork

Nobody plays this fork's desktop client. It exists for the hosts that pin `stable`, and every line that differs from upstream can conflict at the next sync. It holds two kinds of patch: what a host needs and upstream has no way to give, and fixes for real Forge faults. Before adding one:

1. **Find whose fault it is.** Read how Forge's own controllers (`PlayerControllerHuman`, `PlayerControllerAi`) use the code. If the host broke that contract, for example by answering an empty list where Forge expects `null` or by asking the AI's payment planner outside an AI controller, fix the host and leave Forge alone.
2. **Reach the fault by legal play.** A fix comes with a test that plays cards to the fault and fails without the patch. A test that sets a state by hand which play can't reach proves only that the code tolerates that state: call that patch a guard, in its title and in `PATCHES.md`, and say what is known about the real cause.
3. **Add no event, field or hook without its reader.** The host change that uses it is written before the patch merges. When the last reader goes, so does the patch.
4. **Measure speed patches.** Give the time with and without the patch on a board where it matters. Drop a patch whose difference is inside the noise.
5. **Ask what the last patch got wrong.** When a patch needs another patch to repair it, reconsider the first one. At the third fix for the same wrong assumption, decide whether to delete the mechanism before fixing it again.

The automatic mana payment (`ComputerUtilMana`) is where the fork grew fastest. It is the AI's planner, and a human's automatic payment runs it under a temporary AI controller. A host asks it the same way. Patch it only for a board where the desktop's own automatic payment fails, and prefer losing automatic payment for a rare card to another rule in the planner.

## Writing a patch

- Put new code in a new class and leave one call in the upstream file. The busiest upstream files (`GameAction`, `PhaseHandler`, `ComputerUtilMana`, `AiController`, `Card`) conflict most.
- Leave upstream lines you don't need to change exactly as they are: no reformatting, renames, reordering or moved methods.
- Keep existing constructors and signatures when enriching an event or adding a seam, so upstream code still compiles.
- A desktop screen may lose a fork-only feature. It must still compile, and upstream's tests must still pass; don't delete modules, since deletions conflict too.

## `PATCHES.md`

Every patch has an entry, changed in the same pull request as the code:

```
### Short name of what the fork does
- Files: `Class.java`, `path/Other.java`
- Why: what went wrong or was missing, and for whom.
- Remove when: the test, release or upstream change that makes it unnecessary.
```

`python3 .github/scripts/check_patches.py` runs on every pull request. It fails when a file differs from upstream and no entry names it, when an entry names a file that no longer differs, or when a line is missing. It can't tell whether the reasons are true, or whether every patch that shares a file names it, and it skips tests, Markdown and `.github/`. To run it yourself, commit first and pass `HEAD`: without it, new untracked files are missed. Keep the detail in the code and the test, not in the entry.

The `Upstream base:` line is the upstream commit the last sync merged. Every sync updates it.

## Changing the fork

- Branch and pull request against `stable` for every change; never commit to `stable` directly. One pull request per logical change; a planned cleanup may be one large pull request.
- The maintainer grants standing approval to open and merge a fork pull request when the lead is confident the change belongs here and follows the patch rules above. This includes a small, compatible interface with a demonstrated reader. Keep the usual tests, review and CI gates.
- Honour an explicit hold. Ask first if the right layer or rules reading is in doubt, the change breaks an interface or the scope goes beyond the demonstrated need.
- Commit messages, comments and pull request text describe a generic engine improvement. Never name downstream consumers, client protocols or proprietary software.
- Merge into `stable` with a merge commit, never squash or rebase: consumers pin the pull request's head commit, and it must stay in `stable`'s history.
- `origin` is this fork; `upstream`, where configured, is Card-Forge/forge. Never open an issue or pull request on Card-Forge/forge without explicit approval.
- Upstream syncs land as pull requests titled `Sync stable through upstream <sha>`. The `Upstream base:` line in `PATCHES.md` says how fresh `stable` is; older syncs were squashed, so ancestry does not.
