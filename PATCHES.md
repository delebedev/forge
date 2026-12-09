# Fork-Local Patches

Changes on top of upstream Card-Forge/forge. Update this file when adding or removing patches.

## Event enrichments
- `Player` bulk counter replacement and clearing emit typed `GameEventPlayerCounters` totals for every changed counter type
- `GameEventCardChangeZone` — enriched with immutable source, exact/root/stack ability, API, and cost-payment context
- `GameEventCardTapped` — enriched with the source ability that caused the tap
- `GameEventCardSurveiled` — new, carries cause card for per-card surveil tracking
- `GameEventTokenCreated` — enriched with `List<Card>` token refs
- `GameEventCardDestroyed` — immutable affected/source views plus stable source ability context
- `GameEventCardDamaged` and `GameEventPlayerDamaged` — enriched with structural damage source kind (combat, spell/ability, or fight)
- `GameEventCardSacrificed` — enriched with stable source ability and cost-payment context
- `GameEventSpellAbilityCast` — enriched with mana payment source, color, producing ability definition, and stable source ability context
- `GameEventSpellResolved` — enriched with stable source ability context

Legacy constructors remain for enriched event records. `GameEventCardDestroyed.card()` and
`.activator()` now return immutable `CardView` values instead of `Card`; callers assigning those
accessors to mutable `Card` references require migration.
- `GameEventManaAbilityActivated` — new, fired on mana ability resolution
- `GameEventSpellMovedToStack` — new, fired on stack entry
- `GameEventControllerChanged` — new, fired on controller change
- `GameEventExtrinsicKeywordAdded` — new, fired on keyword grants
- `GameEventFlipCoin` — enriched with flipper, source ability, and result
- `GameEventShuffle` — enriched with the resolving source ability

## Seams
- `GameState.beforeStateEffects()` — lets specialized imports finish state restoration before the single settling state check
- `PhaseHandler` main-loop and combat-mutation completion hooks — transient UI-neutral lifecycle callbacks
- `SpellAbility`, `Trigger`, and `StaticAbility` definition IDs — stable identity retained across runtime copy chains; spell and source-trigger identity exposed through `SpellAbilityView`
- `PlayerControllerHuman.selectTargetsInteractively()` — overridable target selection
- `TargetSelection` — routes single-candidate triggered targets through the controller callback
- `DiscardEffect` — routes revealed empty valid-card choices through the controller callback while the default human controller auto-resolves zero-card selections
- `TriggerHandler.getDelayedTriggersSnapshot()` — read-only delayed trigger inspection; the delayed-trigger list is copy-on-write so hosts can snapshot it off the game thread
- `TargetSelectionResult` — result type for the seam
- `Game.unsubscribeFromEvents()` — removes a subscriber from the game event bus so hosts can detach listeners from a running game
- `AITimeoutTracker` — labels each AI session with its decision (attack, block, spell), logs one `AI_TIMEOUT decision=… elapsed_ms=… timeout_ms=… game=… player=…` line when a session ends past its deadline, and notifies an optional expiry listener
- `DraftPickStrategy` — injectable booster-draft bot pick strategy
- `ComputerUtilMana.getManaPaymentPlan()` — returns the automatic payment's test-mode plan as `PaymentStep`s, each mana ability it would activate with the mana `predictMana` says it makes, so a host can show the payment it is about to make; `getManaSourcesToPayCost()` reports the same plan by host card only. `ComputerUtilManaTest.paymentPlanNamesEachActivationAndTheManaItMakes`. Upstream candidate
- `HumanCostDecision` sacrifice, discard, return, unattach, ordinary tap, untap, ordinary exile, enlist, forage, exert, gain-control, remove-counter, and hand-to-library selection — routes exact-count choices through `PlayerController.chooseCardsForCost()`, widened from `CostPartWithList` to `CostPart` for the remove-counter choice
- `HumanCostDecision` reveal and behold selection — routes constrained reveal choices through `PlayerController.chooseCardsForRevealCost()`
- `HumanCostDecision` collect-evidence selection — routes weighted mana-value choices through `PlayerController.chooseCardsForCollectEvidence()`
- `HumanCostDecision` aggregate exile and tap-power selection — routes mana-value, mana-symbol, card-type, shared-type and total-power choices through `PlayerController.chooseCardsForExileCost()` and `chooseCardsForTapCost()`

The `HumanCostDecision` entries already use upstream's `chooseCardsForCost()` wherever the choice is an exact count. The other hooks carry aggregate constraints that hook cannot express, and the desktop overrides reproduce the previous prompts. They are kept until upstream takes the routing; a smaller fork-only form would still replace each inline prompt.

## Utilities
- `FCollection.get` and `anyMatch` — scan the backing list without iterator or stream allocation
- `SpellAbility.getRootAbility()` — reads each parent once, avoiding malformed loop output in the browser JIT
- `Card.keywordsToText()` — splits keyword details into a helper to avoid local-variable collisions in the browser JIT. Kept for correctness, not speed: CheerpJ 4.3 generated code for the unsplit method that nulled a live string builder, and a seeded browser game stalled in it. Retire once a browser runtime without that fault runs a full seeded game through the unsplit method without the `Cannot set properties of null` error
- `CardProperty.cardHasProperty()` — checks its ordered property chain through five chained helper groups. Kept for correctness: CheerpJ 4.3 compiles the unsplit 263-branch chain into one deeply nested function, and on WebKit a hot call from a deep stack exhausts the native stack during that compile, surfacing as a message-less `ArithmeticException`. Pure refactor; upstream candidate. Retire if upstream adopts it or a browser runtime compiles the unsplit method from a deep stack without the fault
- `GameAction.checkStaticAbilities()` and `Card.getAbilityText()` — a creature's ability text lists the block restrictions (`CantBlockBy`, `MinMaxBlocker`) other cards put on it, and upstream finds them by checking the conditions of every static ability in the game, once per creature whose keywords a static pass updated. A static that grants a keyword to every creature of a type (Goblin Chieftain) updates all of them for each token that enters, so a resolution that makes ~150 tokens took cubic time in the board size, worse when conditions scan the battlefield (same code at upstream `9ec314ef228`). The fork collects the active restrictions once per batch of view updates (`Game.getBlockRestrictionStatics()`) and checks a static's mode before its conditions; the text is unchanged. `BlockRestrictionTextTest`. Upstream candidate
- `ReplacementHandler.withStableCantHappenChecks()` and `rememberWhileStable()` — a host that checks many abilities for payability in a row (every activated ability of a player each priority) asks, per check, whether each mana source can become tapped (a full scan of the game's replacement effects per source) and which static abilities let summoning-sick creatures activate (a full scan of the game's static abilities per sick source). On a board where every creature taps for mana that is quadratic per check. Inside the scope the handler remembers Tap and Untap "can't happen" verdicts, the CantHappen effects in play, the static abilities `StaticAbilityActivateAbilityAsIfHaste` reads and the sources `ComputerUtilMana.getAvailableManaSources()` returns, and forgets them on any game event, static ability check or replacement run, when a card becomes tapped or untapped or is marked used to pay (`Card.setTapped`, `Card.setUsedToPay`: probes and cost adjustments change them and restore them without an event), and at the start of each outermost scope. Only the scope's thread uses them; other callers are unchanged. `CardState.getTriggers()` is cached and re-validated like `getStaticAbilities()`, and the cached getters read split states with one lookup (`Card.getSplitState()`). `StableCantHappenChecksTest`, `PerfPatchRulesTest` (trigger cache against the uncached build), `CopiedCardTraitsTest` (a copy's split-state lookup creates no state). Upstream candidate
- `CardStorageReader` — accepts a verified build-generated ZIP name index, with ordinary lazy scan fallback
- Card text newline formatting — uses literal replacement without regex compilation
- `CardDb.quietInit` — suppress card-init warnings in test harnesses
- `FileSection.getInt()` — returns the configured default for absent optional values without exception-driven parsing
- `GameState` puzzle cards support `CommanderCast:N` — seed prior command-zone cast counts for commander-tax fixtures
- `SpellAbilityChoicesIterator` and `GameAction` — use JDK combination iteration and dependency-cycle handling so headless runtimes do not require general-purpose math and graph libraries; `forge-ai` and `forge-game` drop commons-math3 and jgrapht, and `forge-lda`, which still uses commons-math3, declares it directly

## Fixes
- `PlaySpellAbility` — declined or incomplete card selections leave resolution costs unpaid
- `DeckFormat` — rejects a lone Background commander while preserving legal Choose a Background pairs
- `GameRules` / `MulliganService` — allow a game host to grant a first free mulligan alongside multiplayer and Brawl defaults
- `LondonMulligan.keep()` — defers bottom-card selection until the kept hand, preserving full-size redraw decisions and the controller's final-hand-size calculation; `cardsToBottomIfKept()` reports those deferred cards at each keep decision; `OpeningHandTest`'s two-mulligan cases therefore see seven cards with two to put back
- `GameAction` — dispatches replacements for cards found searching a library even when the destination is that same library, preserving ordinary reorder suppression
- `AiAttackController.declareAttackers` — applies the parallel forced-attack checks in attacker order after the pool returns, so forced attackers and their `Combat` order do not depend on thread scheduling
- `AiController` — keeps diagnostic stack-sampling failures inside AI timeout recovery
- `ComputerUtilMana` — uses actual paid activation mana costs, reserves filter startup mana without stranding colors those filters cannot produce, and prefers reusable source modes without sacrificing required-color preference
- `ComputerUtilMana` — predicts pool-doubling output after reserving activation funding, preserves floating mana for the multiplier, and restores original pool objects after affordability checks
- `ComputerUtilMana` — reuses sacrifice-only mana abilities while reserving distinct eligible permanents across predictive activations and source abilities
- `ComputerUtilMana` — counts a free multi-mana source with an activation side effect (Ancient Tomb) as required for a generic cost when the other sources cannot cover it, so it pays first and no extra source is tapped; the promotion runs after the Manabarbs life-cost sort so that sort cannot move a required source back. Retire when `requiredSelfDamagingMultiManaSourcePaysWithoutAnExtraLand` and `requiredSelfDamagingMultiManaSourceStaysFirstUnderManabarbs` in `ComputerUtilManaOrderTest` pass on upstream's `ComputerUtilMana`
- `ComputerUtilMana` — leaves out a reflected mana ability with nothing to reflect (Mox Amber without a legendary creature or planeswalker) when grouping payment sources, so it is not counted as free mana and a Signet still pays first when the other sources fall short. Retire when `reflectedSourceWithNothingToReflectDoesNotBlockAFilterPayment` in `ComputerUtilManaFilterTest` passes on upstream's `ComputerUtilMana`

The `ComputerUtilMana` entries were rechecked against upstream's redesigned payment at `b04e750a377e`. With upstream's `ComputerUtilMana` and `ManaSacrifice`, 9 of the 49 mana tests fail: seeded and chained net-positive filters, the free-mode filter choice, floating-mana pool doubling, and repeatable sacrifice sources. Upstream has no floating-mana reservation, so the required-color guard (`floatingRequiredColorIsNotReservedForAnUnrelatedFilter`) only protects the fork's own reservation and still fails when disabled. Retire an entry when its tests in `ReserveManaSourcesTest`, `ComputerUtilManaFilterTest` or `ComputerUtilManaSacrificeTest` pass on upstream's `ComputerUtilMana`.
- `CardDb.contains()` — resolves named cards through lazy loading so cold deck imports accept exact printings
- `AbstractMulligan.mulligan()` — dropped unconditional 100ms pacing sleep (GUI animation pacing; headless callers paid it per mulligan)
- `InvestigateEffect` — token-created events contain only tokens from the current player iteration
- `MagicStack.peekAbility()` — returns no ability when the stack is empty
- `SpellAbilityRestriction.checkTimingRestrictions()`, `SpellAbilityCondition.areMet()` and `StaticAbility.checkConditions()` — treat an opponent-turn restriction or condition and an `ExtraTurn` static condition as unmet before the first turn begins, when there is no turn player, instead of throwing. `AITest.createGameBeforeFirstTurn()` builds that game for tests. Retire when `SpellAbilityRestrictionTest`, `SpellAbilityConditionTest` and `StaticAbilityTest` pass on upstream
- `ChooseTypeEffect.resolve()` — with `Type$ Creature | MostPrevalentInDefinedZone$`, the type list comes from `CardFactoryUtil.getMostProminentCreatureType()` over the zone and is empty when the zone holds no creature card, or (with `Note$`) when every prevalent type is already noted, such as two opponents sharing one. Upstream throws `RuntimeException("... resulted in no types to choose from")` there (same code at upstream `894c73fb643`), stopping the game as Banescale Serpent or Favored Enemy (the only scripts with the parameter) enters. The fork treats that empty list like the existing `TypesFromDefined$` exemption: nothing is noted and the effect resolves. Every other shape (`ValidTypes$`, the full type lists, `CreatureInTargetedDeck`) still throws, since an empty list there is a script error. `ChooseTypeEffectTest` (uses only `AITest` helpers upstream has): three cases throw on upstream, a creature-library control passes on both. Upstream candidate; retire when that test passes on upstream
- `CardProperty` `DifferentSector` — a creature without a sector designation is in no sector, so it is never in a different sector from another creature. Space Beleren's +1 (`CantBlockBy` with `ValidBlockerRelative$ Creature.DifferentSector`) lasts the turn, but sectors are assigned (704.5u) only while a permanent with space sculptor is on the battlefield; after Space Beleren leaves, a creature that enters has no sector. Upstream dereferences the null sector (`source.getSector().equals(...)`, same code at upstream `894c73fb643`) and the `NullPointerException` at declare blockers ends the game; with only the blocker unsectored it reports a different sector and forbids the block. Reading: 702.158e defines "same sector" as each having the same designation, and the Gatherer ruling says that once no permanent with space sculptor is on the battlefield all sector assignments are lost and the +1 no longer restricts blocking; so a creature without a sector is not restricted. Not changed: Forge does not clear sectors when the last space sculptor permanent leaves (702.158b), so two creatures assigned before it left still restrict each other that turn. `SectorBlockRestrictionTest` (uses only `AITest` helpers upstream has): three cases fail on upstream, the two-sector control passes on both. Upstream candidate; retire when that test passes on upstream
- `TriggerChangesZone.performTest()` and `Zone.getCardsAddedThisTurn()` — an enters trigger with `ValidCard$` looks the entering card up among the cards that entered its controller's battlefield this turn. When control of the card changed after it entered and before the waiting trigger was checked (an entering card given to another player while the stack stays frozen), the card is not on that list: upstream sorts `List.of()` when the new controller had nothing enter (`UnsupportedOperationException`) and calls `get(-1)` otherwise (`IndexOutOfBoundsException`), and either ends the game (same code at upstream `894c73fb643`). The fork looks the card up in every player's battlefield record (the entry is in the battlefield it entered), so a "creature you control enters" trigger still goes to the player who controlled it as it entered, and tests the card as it is now only when no record holds it; `Zone.getCardsAdded` also returns a fresh list for an empty record, which covers the same sort in `CardProperty` `ExiledWithSourceLKI`. `EnteredCardControllerChangeTest` (uses only `AITest` helpers upstream has): the two crash cases throw on upstream; the Impassioned Orator case checks which player's trigger fires. Sent upstream as Card-Forge/forge#13247; retire when that test passes on upstream
- `MagicStack` — synchronizes an existing stack-item view with its spell ability before publishing a stack-entry event
- `DiscoverEffect` — treats a declined play-effect cast as the hand fallback
- `TrackableSerializer` — keeps fork-added events that carry engine objects (`GameEventCardSurveiled`, `GameEventControllerChanged`, `GameEventExtrinsicKeywordAdded`, `GameEventTokenCreated`) on the hosting side instead of serializing them to network clients
- `viconia_nightsingers_disciple.txt` — combines duplicate `AddKeyword$` parameters into one `Haste & Prismatic` grant so the card keeps both keywords
- `ManaRefundService`, `ManaPool` and `ComputerUtilMana` — a reversed payment refunds what paid for each mana ability before reversing an earlier one, removes the exact mana an ability produced from the pool, and records the source floated for a Signet-like cost as paying for that ability, so a failed automatic payment untaps a Signet, its land and a filter paid with its mana. Retire when the failed-payment tests in `ManaRefundServiceTest` pass on upstream

## Build
- `AGENTS.md` — fork contributor and agent instructions
- Root `pom.xml` `versionCode` — held at the version downstream builds consume; upstream version bumps are adopted deliberately
