# Fork-local patches

What this fork changes on top of Card-Forge/forge. The rules for adding, keeping and removing an entry are in `AGENTS.md`; `.github/scripts/check_patches.py` compares the file names here with the real difference.

Upstream base: `e13175b6b7ea8a11a4c34b7d9e69b922d3181498`

"Host" means a program that runs Forge's engine with its own screens instead of the desktop client. A "Remove when" that names a test means: when the board that test plays gives the same result on upstream's code. Some of these tests use classes or methods only this fork has and must be adapted first; failing to compile on upstream is not a reason to keep a patch.

## What hosts need: events

### Events say what caused them
- Files: `GameEventZoneChangeCause.java`, `GameEventCardChangeZone.java`, `GameEventCardDestroyed.java`, `GameEventCardSacrificed.java`, `GameEventCardTapped.java`, `GameEventShuffle.java`, `GameEventFlipCoin.java`, `GameEventSpellResolved.java`, `GameAction.java`, `Card.java`, `Player.java`, `FlipCoinEffect.java`
- Why: a host shows which ability moved, destroyed, tapped or shuffled something, and upstream's events carry only the affected card. Old constructors remain, except that `GameEventCardDestroyed.card()` and `.activator()` return a `CardView`.
- Remove when: upstream's events carry the source ability, or no host reads it.

### Life changes report their cause
- Files: `GameEventPlayerLivesChanged.java`, `GameEventZoneChangeCause.java`, `Player.java`
- Why: a host needs to credit each life change to the card or ability behind it, including simultaneous damage from multiple creatures with lifelink, and to tell damage from life paid or lost. All of it is known where the event is sent.
- Remove when: upstream's event carries what `LifeChangeCauseTest` checks, or no host uses it.

### Damage events name their kind and cover every damaged permanent
- Files: `DamageSourceKind.java`, `GameEventCardDamaged.java`, `GameEventPlayerDamaged.java`, `Card.java`, `Player.java`
- Why: a host shows combat, spell and fight damage differently, and upstream fires no event for damage to planeswalkers and battles (CR 120.3c, 120.3h). `GameEventCardDamaged` has no old constructor: callers pass a `DamageSourceKind`.
- Remove when: `NoncreatureDamageEventTest` passes on upstream and its events tell combat, spell and fight damage apart.

### Cast events carry the mana that paid
- Files: `GameEventSpellAbilityCast.java`
- Why: a host shows which source paid which colour; the event is the last point where that is known for the cast.
- Remove when: upstream's event carries the payment, or no host reads it.

### New events: surveil, control change, mana ability
- Files: `GameEventCardSurveiled.java`, `GameEventControllerChanged.java`, `GameEventManaAbilityActivated.java`, `IGameEventVisitor.java`, `AbilityManaPart.java`, `GameAction.java`, `Player.java`
- Why: these changes happen without any upstream event, so a host's screen stayed wrong. The desktop's network game drops the first two with a logged warning.
- Remove when: upstream fires an event for each.

### New event: a die's final result
- Files: `GameEventDieResult.java`, `IGameEventVisitor.java`, `RollDiceEffect.java`, `CostRemoveStoredRoll.java`
- Why: a host shows who rolled, for which ability, and the number the effect uses. Upstream's `GameEventRollDie` has only the sides and the number thrown, and fires before dice are ignored, rerolled or modified.
- Remove when: an upstream event carries the roller, the ability and the final result of each die, or no host reads it.

### Player counter changes report each counter type
- Files: `Player.java`
- Why: replacing or clearing all of a player's counters fired one event without a type or an amount.
- Remove when: upstream's `setCounters` and `clearCounters` report old and new totals by type.

### Hosts can stop listening to a game
- Files: `Game.java`
- Why: a host detaches its listener from a game that is still running; upstream can only subscribe.
- Remove when: upstream adds an unsubscribe call.

## What hosts need: decisions and state

### Animate and GainControl expose their active layers
- Files: `ContinuousEffectObserver.java`, `Game.java`, `Card.java`, `AnimateEffect.java`, `ControlGainEffect.java`
- Why: hosts need the source and lifetime of type and base-stat layers from Animate and temporary control layers from GainControl. The final characteristics and controller can be identical across effects.
- Remove when: upstream exposes the source and membership of these layers, or no host reads them.

### Read the mana price of an X announcement
- Files: `CostAdjustment.java`, `CostTapType.java`, `ManaXQuote.java`
- Why: a host can show how much of X is covered by reductions and bound casts and activated abilities when deterministic resources can pay them. The quote reserves shared tap resources, leaves uncertain bounds open, and doesn't enter payment.
- Remove when: upstream offers both answers for the X announcement, or no host reads them.

### Optional casts can describe fixed effect differences
- Files: `CastOfferEffect.java`
- Why: an engine host can compare a fixed damage spell before targeting. Full stack descriptions need resolution context and are not safe to call then.
- Remove when: upstream exposes the same literal optional-cost facts without evaluating the spell, or no host reads them.

### Cost choices go through the player controller
- Files: `HumanCostDecision.java`, `PlayerController.java`, `PlayerControllerAi.java`, `PlayerControllerHuman.java`
- Why: upstream asks for sacrifice, discard, exile, tap, reveal, counter and evidence costs in inline desktop prompts that a host cannot answer. Exact counts use upstream's `chooseCardsForCost()`; four extra methods carry limits it can't express, such as total power or mana value. `null` means the player declined; an empty list is an answer.
- Remove when: upstream routes these prompts through `PlayerController`.

### Target choices go through the player controller
- Files: `PlayerControllerHuman.java`, `TargetSelection.java`, `TargetSelectionResult.java`
- Why: upstream picks targets in a desktop input class and takes a triggered ability's only card target without asking. A host replaces the selection by overriding `selectTargetsInteractively()`.
- Remove when: upstream lets a controller answer target selection as a whole.

### A revealed hand reaches the chooser through the discard choice, even an empty one
- Files: `DiscardEffect.java`, `PlayerControllerHuman.java`
- Why: when nothing can be discarded, upstream shows the chooser the hand in a separate reveal. A host that shows the hand as part of the choice needs the same call in both cases. `DiscardRevealTest` covers who sees the hand and passes on upstream too.
- Remove when: no host shows the hand through that choice.

### Hosts hear when the main loop settles or combat changes
- Files: `PhaseHandler.java`
- Why: a host refreshes its screen at the points where the engine has finished a step of work, which no event marks. A host installs up to five callbacks: before the main loop, after each loop step, after attackers and after blockers are declared, and after combat ends. Unset callbacks do nothing.
- Remove when: upstream has such a callback.

### Hosts can pay one attack declaration as a unit
- Files: `AttackCostPayment.java`, `PhaseHandler.java`, `PlayerController.java`
- Why: a controller can pay all of its player's attack costs together or decline the attempt before Forge commits attackers. Delegation does not grant payment authority; delegated declarations and controllers that do not handle the declaration use per-attacker payment.
- Remove when: upstream lets a controller pay a declaration as a unit and retry it on decline.

### Hosts can ask which creatures still have to block
- Files: `CombatUtil.java`
- Why: `validateBlocks` stops at the first creature that does not block as it must. A host that marks every such creature asks about each one through the same check.
- Remove when: upstream answers for one creature, or no host reads it.

### Rejected team blocks leave the rejected assignments editable
- Files: `CombatUtil.java`, `PhaseHandler.java`, `TeamBlockDeclaration.java`, `CamouflageEffect.java`
- Why: retrying a rejected combined block with the old assignments could leave neither teammate eligible to declare. Withdraw the rejected assignments, keep unrelated blocks, and check the refreshed combined declaration. When an effect replaces the declaration, respect the team's blocker limit during assignment instead of repeating the effect.
- Remove when: upstream can replay `TwoHeadedGiantTest.aRejectedTeamBlockCanBeWithdrawnAfterTwoAttempts`.

### Ask whether one creature may block with the others
- Files: `CombatUtil.java`
- Why: `validateBlockRestrictions` gives one text for the first problem. A host that names every creature that can't block alone, or needs others to block too, asks about each one through the same check.
- Remove when: upstream offers a check per creature, or hosts stop calling `validateBlockRestriction`.

### Abilities keep one identity across copies
- Files: `Ability.java`, `SpellAbility.java`, `SpellAbilityView.java`, `StaticAbility.java`, `Trigger.java`, `WrappedAbility.java`
- Why: upstream gives every copy of an ability a new ID, so a host can't tell that the ability on the stack is the one the player chose, or which trigger made it.
- Remove when: upstream's views expose an ID that survives copying.

### Hosts can read waiting delayed triggers
- Files: `TriggerHandler.java`
- Why: a host shows delayed triggers while the game thread changes them, so the list is copy-on-write and has a read-only snapshot.
- Remove when: upstream exposes the list safely.

### Hosts can read how often a planeswalker can still activate
- Files: `StaticAbilityNumLoyaltyAct.java`, `SpellAbilityRestriction.java`
- Why: a host shows whether a loyalty ability is still available. The legality check and the count now share one calculation, so they can't disagree.
- Remove when: upstream exposes the remaining activations.

### Hosts can grant a free first mulligan
- Files: `GameRules.java`, `MulliganService.java`
- Why: upstream decides from the format and player count alone; hosts offer it in other games.
- Remove when: upstream makes it a game rule setting.

### London mulligan puts cards back only when the hand is kept
- Files: `LondonMulligan.java`
- Why: a player decides on the full seven cards and puts cards back once, on keeping. Upstream asks after every redraw, which is how CR 103.5 orders it; the final hands are the same. The kept hand size is recorded after the cards go back.
- Remove when: no host needs the decision on seven cards.

### Mulligans don't sleep
- Files: `AbstractMulligan.java`
- Why: upstream waits 100 ms per mulligan for a desktop animation, on the game thread.
- Remove when: upstream moves the wait to the desktop.

### A host can say "pay this with mana only"
- Files: `ManaCostBeingPaid.java`, `ComputerUtilMana.java`, `ManaPaymentPlanning.java`
- Why: when the player chose mana for a Phyrexian symbol, the automatic payment must not pay life for it. `ComputerUtilManaTest.aManaOnlyCostPaysNoPhyrexianSymbolWithLife`.
- Remove when: upstream's payment takes the player's choice for each symbol.

### Hosts can read the automatic payment before making it
- Files: `ComputerUtilMana.java`
- Why: a host shows which abilities will pay and what each makes. `getManaPaymentPlan()` is upstream's test payment, with its steps recorded.
- Remove when: upstream returns the plan with the mana, not only the source cards.

### Test positions load more state
- Files: `GameState.java`
- Why: hosts load positions from puzzle files. `beforeStateEffects()` lets them finish restoring before the first state check, `CommanderCast:N` sets a commander's tax, and a player's counters are set through `setCounters()`, which reports each type; upstream adds them silently.
- Remove when: no host loads positions through `GameState`.

### Card set warnings can be silenced
- Files: `CardDb.java`
- Why: loading the card database without printings prints a warning for every card. `CardDb.quietInit` is off by default.
- Remove when: upstream logs them through a logger.

## Browser build and speed

### Cards load from a prepared index
- Files: `CardStorageReader.java`
- Why: a browser build can't afford to list 30,000 script names from the ZIP at each start. Without a valid index the reader scans as upstream does.
- Remove when: card loading in the browser build is fast enough without it.

### A random card name is picked without reading every card
- Files: `CardFaceIndex.java`, `CardStorageReader.java`, `StaticData.java`, `ChooseCardNameEffect.java`
- Why: with cards loaded on demand, an effect that names a random card first read every script, which stopped a browser game for 14 to 20 seconds, and up to a minute on a busy machine. The index now also holds each face's types and mana cost, so the filter needs no scripts.
- Remove when: `RandomCardNameLazyLoadingTest` passes on upstream.

### Dependency loops are found without jgrapht
- Files: `GameAction.java`, `forge-game/pom.xml`
- Why: the browser build can't link jgrapht 1.5.2: it needs `Constructor.canAccess`, which TeaVM does not have.
- Remove when: the browser build links and passes with upstream's code.

### Card property checks are split into five methods
- Files: `CardProperty.java`
- Why: HotSpot never compiles a method above 8,000 bytes of bytecode, and upstream's is 14,246. With 30 permanents one check takes about 230 ns split and 2,300 ns unsplit.
- Remove when: upstream splits the method.

### Ability text finds block restrictions once per batch
- Files: `BlockRestrictionSources.java`, `Card.java`, `Game.java`, `GameAction.java`
- Why: upstream searches every static ability again for each creature whose text changes. Making 150 Goblins beside ten permanents with static abilities took 1.8 s without this and 0.75 s with it (2026-12-22).
- Remove when: that board is as fast on upstream.

### Many payability checks in a row share their scans
- Files: `StableCantHappenChecks.java`, `ReplacementHandler.java`, `StaticAbilityActivateAbilityAsIfHaste.java`, `Card.java`, `Game.java`, `GameAction.java`, `ComputerUtilMana.java`
- Why: a host asks at every priority which abilities the player can pay for, and each question scans the whole board for each mana source. Eight questions with 150 summoning-sick mana creatures took 18 ms without this and 1.6 ms with it (2026-12-22). Only code inside `withStableCantHappenChecks()` is affected.
- Remove when: hosts stop asking for every ability at each priority.

### Combat predictions and payment checks share their board searches
- Files: `StaticAbilitySources.java`, `StableCantHappenChecks.java`, `ReplacementHandler.java`, `GameEntity.java`, `CardState.java`, `StaticAbilityAssignCombatDamageAsUnblocked.java`, `StaticAbilityAssignNoCombatDamage.java`, `StaticAbilityBlockRestrict.java`, `StaticAbilityCantAttackBlock.java`, `StaticAbilityCantPreventDamage.java`, `StaticAbilityCantRegenerate.java`, `StaticAbilityCombatDamageNegatePower.java`, `StaticAbilityCombatDamageToughness.java`, `StaticAbilityMustAttack.java`, `StaticAbilityWitherDamage.java`, `ComputerUtil.java`, `ComputerUtilCombat.java`, `ComputerUtilMana.java`, `AiAttackController.java`, `Combat.java`, `IterableUtil.java`
- Why: the AI predicts the coming combats many times while it picks a spell, and each pair of creatures searched the whole board for the same few abilities. AI turns on four-player boards of 50 to 70 permanents took 30 s and more in a browser. The searches are shared only inside `withStableCantHappenChecks()`, and these searches do not remember whether an ability applies, so choices and random draws stay the same. "Combat predictions work out each pair of creatures once" lists the answers that are remembered. Two smaller savings apply everywhere: `CardState` remembers which replacement effects a card's types give it, and `IterableUtil` filters without streams.
- Remove when: those boards are as fast on upstream.

### Searches for one kind of static ability do not copy every card's abilities
- Files: `StaticAbilitySources.java`, `CardState.java`, `CardLists.java`, `ComputerUtilAbility.java`, `StableCantHappenChecks.java`, `ReplacementHandler.java`, `GameAction.java`, `CardFactoryUtil.java`, `TargetRestrictions.java`, `CastLookahead.java`, `CostAdjustment.java`, `StaticAbilityAlternativeCost.java`, `StaticAbilityCantBeCast.java`, `StaticAbilityCantTarget.java`, `StaticAbilityCastWithFlash.java`, `StaticAbilityColorlessDamageSource.java`, `StaticAbilityDevotion.java`, `StaticAbilityTurnPhaseReversed.java`
- Why: whether a card can be targeted, cast another way or cast with flash is asked for every card, and each question copied and read the abilities of the whole board. The longest AI turn of a four-player game took 171 s of processor time on the JVM without this and 120 s with it (2026-12-29). Each card now keeps the set of its abilities' modes, checked against the same stamps as its ability list on every read, and one search serves a whole list of targets or playable cards. A static ability check keeps no answer found halfway. Choices and random draws stay the same.
- Remove when: `StaticAbilitySearchTest` passes on upstream.

### Looking for ways to cast a spell skips effects that cannot add one
- Files: `CastLookahead.java`, `GameActionUtil.java`
- Why: with any effect that grants an ability to spells, upstream runs two full static ability checks for every card the player might cast. Effects that only grant ripple, cascade or the like never change how a spell can be cast. Upstream also runs them for every card with another form (another face, face down, bestowed); they are skipped when no effect tells the two forms apart.
- Remove when: upstream makes that check cheap.

### Casting combines a zone permission with at most one alternative cost
- Files: `GameActionUtil.java`
- Why: static alternative costs lack a keyword cost marker, so a casting permission could apply a second alternative cost. Zone-only permissions and additional costs still apply.
- Remove when: `CompetingAlternativeCostsTest` passes on upstream.

### A cast prohibition can name its static ability
- Files: `StaticAbilityCantBeCast.java`
- Why: a host explaining an unavailable cast needs the first ability the existing rules check matched, not just the boolean result.
- Remove when: upstream exposes the matched ability from the same scan.

### Huge counter amounts skip triggers nobody has
- Files: `Card.java`, `Player.java`, `TriggerHandler.java`
- Why: upstream runs one trigger pass per counter, so doubling a creature with 2^26 counters took 2 to 3 s with no trigger listening. A trigger that counts each counter still sees them all.
- Remove when: `CounterAddedTriggerTest` passes on upstream.

## AI clock and repeatable games

### AI thinking time can be recorded and repeated
- Files: `AITimeoutTracker.java`, `AiController.java`, `AiAttackController.java`, `ForcedAttackChecks.java`, `FlatMonteCarloPicker.java`, `StormSolver.java`, `MyRandom.java`
- Why: the AI stops thinking when its time is up, so a recorded game played differently on a faster or slower device and bug reports could not be reproduced. The tracker journals where the clock cut in, and a replay cuts at the same places, from its start or from the middle of a restored game. It also reports late decisions with the kind of decision. The two simulation searches read the clock as upstream does and only mark the replay as not repeatable.
- Remove when: hosts stop replaying recorded games.

### Forced attackers are applied in attacker order
- Files: `AiAttackController.java`, `ForcedAttackChecks.java`
- Why: upstream's worker threads add forced attackers as they finish, so the order, and the game, depended on thread timing.
- Remove when: `AiAttackControllerOrderTest` passes on upstream.

### Looking up a token's rules draws no random number
- Files: `TokenDb.java`, `DeckHints.java`, `ComputerUtilCard.java`
- Why: `getToken()` picks a random printing from the game's random stream, so a game with a fixed seed played differently depending on which games ran before it.
- Remove when: `TokenRulesLookupTest` passes on upstream.

## Fixes: games that ended or hung

### Required damage targets make progress
- Files: `DamageDealAi.java`
- Why: a suspended Furious Reprisal could keep trying to add the same Darksteel Myr instead of choosing a second legal target.
- Remove when: the required-target regressions in `DamageDealAiTest` pass on upstream.

### Games in one process can look up tokens at the same time
- Files: `TokenDb.java`
- Why: every game shares the token database, which fills plain collections during lookups. Two games making tokens at once could throw, or one could pick from a printing list the other had only half loaded.
- Remove when: `TokenDbSharedLookupTest` passes on upstream and `extraTokensByName` is a concurrent map there; no test covers that map.

### AI copies of a copy no longer overflow the stack
- Files: `CopySpellAbilityAi.java`
- Why: with Jeska's Will on the stack and Reverberate in hand, weighing the copy weighed the copy again without end.
- Remove when: `CopySpellAbilityAiTest` passes on upstream.

### Choosing the most common creature type in an empty zone
- Files: `ChooseTypeEffect.java`
- Why: Banescale Serpent and Favored Enemy threw when the zone held no creature card, or every common type was already noted.
- Remove when: `ChooseTypeEffectTest` passes on upstream.

### Copies of double-faced cards that hold only one face
- Files: `CopyPermanentEffect.java`, `CardCopyService.java`, `Card.java`
- Why: a clone of a double-faced card, or a token copy of a face-down one, promised a back face it did not have, and reading that face threw.
- Remove when: `CardCopyServiceTest` passes on upstream.

### Space sculptor sectors end when they should
- Files: `CardProperty.java`, `Card.java`, `GameAction.java`
- Why: after Space Beleren left, a creature without a sector threw at declare blockers, and old sectors kept restricting blocks (CR 702.158b).
- Remove when: `SectorBlockRestrictionTest` passes on upstream.

### A control effect can end on the card that made it
- Files: `Card.java`, `GameAction.java`
- Why: a Roil Elemental that targeted itself, or two that held each other, ended the game with a stack overflow when another player took one. Ending "for as long as you control" ran before the card moved and led back to the same card.
- Remove when: `ControlWhileYouControlTest` passes on upstream.

### Endless loops against a player who can't lose
- Files: `Player.java`
- Why: losing life reset the count that ends an endless loop as a draw, so a drain loop against Platinum Angel never ended (CR 104.4b).
- Remove when: `MandatoryLoopTest` passes on upstream.

### The AI never stops choosing targets for counters
- Files: `CountersPutAi.java`
- Why: with up to two +1/+1 counters to place, the AI could choose an opponent's creature that dies when targeted, such as Phantasmal Bear, for every target. A second copy of a target is not added, so the search never ended, and the AI time limit is not checked inside it.
- Remove when: `CountersPutAiTest` passes on upstream.

### Blockers that divide damage, with an AI attacker
- Files: `ComputerUtilCombat.java`, `PlayerControllerAi.java`
- Why: Butcher Orgg blocking beside a creature with banding threw in the AI's damage split.
- Remove when: `BandingDividedDamageTest` passes on upstream.

### Declining to put graveyard cards into a library
- Files: `PlaySpellAbility.java`
- Why: declining Jötun Grunt's upkeep cost threw instead of leaving it unpaid.
- Remove when: `DeclinedLibraryCostShould` passes on upstream.

### No opponent named to choose a modal spell's mode
- Files: `CharmEffect.java`
- Why: a host's player can back out of naming the opponent who chooses the mode (Misfortune, Fatal Lore, Library of Lat-Nam); the null answer threw instead of cancelling the cast.
- Remove when: `CharmChooserTest` passes on upstream.

### Puzzle cards load as manifested or cloaked
- Files: `GameState.java`
- Why: `|FaceDown:Manifested` and `|FaceDown:Cloaked` threw as the card entered.
- Remove when: `GameStateFaceDownTest` passes on upstream.

### A failed stack dump doesn't stop an AI timeout
- Files: `AiController.java`
- Why: where thread stacks are unavailable, as in a browser, printing one threw inside the timeout recovery.
- Remove when: upstream guards or drops the dump.

### Counters stop at 9999
- Files: `CounterLimit.java`, `GameEntity.java`, `GameEntityCounterTable.java`, `Card.java`, `Player.java`, `ReplaceCounterEffect.java`, `CountersMoveEffect.java`, `CountersPutEffect.java`
- Why: repeated doubling passed the 32-bit limit and ended the game with "count cannot be negative". This is a deliberate limit of the fork, not a rule: a permanent, card or player holds at most 9999 counters of one kind. Counters past it are not put there, so nothing triggers for them, and a move leaves on the source what the destination has no room for. Replacement effects see what was asked for, up to 1,000,000, and temporary counters are taken back only as far as they were put.
- Remove when: upstream bounds counter totals itself; `CounterLimitTest` names the cases it must cover.

### No one is asked once a player takes a one-time offer
- Files: `sin_prodder.txt`, `distant_memories.txt`, `ChooseGenericAi.java`
- Why: every player was asked even after one had said yes. With Sin Prodder the next AI opponent read the card that had left, which ended the game; with Distant Memories the others were asked about a card already in hand. The AI's Sin Prodder check is a guard.
- Remove when: `FirstYesEndsChoiceTest` passes without it.

### AI picks a number when its random range is empty
- Files: `AiController.java`
- Why: the game threw when an AI played Goblin Game at 1 or 2 life or faced an opponent at no life, or resolved Plunge into Darkness with no life to pay.
- Remove when: `AiNumberAtLowLifeTest` passes on upstream.

## Fixes: wrong play

### Archenemy Commander uses shared hero turns and life
- Files: `GameRules.java`, `RegisteredPlayer.java`, `PhaseHandler.java`, `Player.java`, `CountersProliferateEffect.java`, `ComputerUtilCombat.java`, `BounceValue.java`, `GameLobby.java`, `PlayerView.java`, `TrackableProperty.java`
- Why: combining Commander and Archenemy requires 60 starting life per side, shared hero turns and combat, and the archenemy's first draw. Poison and commander damage remain individual.
- Remove when: upstream supports Archenemy Commander under CR 904.13.

### AI card names obey the effect's limits
- Files: `PlayerControllerAi.java`, `CardNameChoices.java`
- Why: without custom AI logic, the AI could name a card the effect disallows, such as a sorcery for Psychic Paper.
- Remove when: `ChooseCardNameAiTest` passes on upstream.

### Fused spells cannot be cast from the graveyard
- Files: `GameActionUtil.java`
- Why: granting flashback replaced the Fuse keyword and its hand restriction on the combined spell. The alternative cast must obey the original Fuse restriction before the keyword changes.
- Remove when: `FuseZoneTest` passes on upstream.

### AI can replay a spell an earlier check skipped
- Files: `ComputerUtil.java`, `ReplayProbe.java`
- Why: upstream stops endless replay checks with the ability's skip flag, so a flag left by an earlier cast attempt hides the spell from Arcane Heist. The fork tracks the checks in progress separately.
- Remove when: `ReplaySpellTargetTest.arcaneHeistChoosesASkippedSpellForFree` passes on upstream.

### Splitting "up to N" below the maximum
- Files: `PlayerControllerHuman.java`
- Why: with Lathiel, splitting fewer counters than allowed left the targeting unfinished, and the ability did nothing.
- Remove when: `DividedUpToTargetingTest` passes on upstream.

### Costs whose X has a minimum
- Files: `Cost.java`
- Why: "Remove one or more counters" was payable with none, and the prompt then accepted any X.
- Remove when: `CostXMinimumTest` passes on upstream.

### Cost previews count the activation being weighed
- Files: `CostAdjustment.java`
- Why: a cost that depends on activations this turn was previewed at one price and charged at another.
- Remove when: `ActivationCostPreviewTest` passes on upstream.

### Garth One-Eye copies the name just chosen
- Files: `ChooseCardNameEffect.java`, `PlayEffect.java`, `CloneEffect.java`
- Why: once all six names were used, he copied the last one again.
- Remove when: `CopyFromChosenNameTest` passes on upstream.

### Life bids rise by any amount
- Files: `BidLifeEffect.java`
- Why: Pain's Reward and similar cards offered only raises of one to nine.
- Remove when: `BidLifeEffectTest` passes on upstream.

### Library searches that end in the same library
- Files: `GameAction.java`
- Why: effects that replace finding a card during a search were skipped when the card stayed in the library.
- Remove when: upstream runs those replacements for a move inside the library.

### AI leaves "choose a card" abilities alone when nothing can be chosen
- Files: `ChooseCardAi.java`, `ChooseFromNothing.java`, `ActivationGuard.java`
- Why: the AI spent every spare white mana on Akiri with no equipped creature. `ActivationGuard.chooseCard()` is no longer reached; carry upstream changes to it into `ChooseFromNothing`.
- Remove when: `ChooseCardAiTest` passes on upstream.

### AI doesn't pay to choose the same card again
- Files: `ChooseCardAi.java`, `ChooseFromNothing.java`, `ActivationGuard.java`
- Why: the AI paid life to Koh, the Face Stealer again and again for the card it had already chosen. Upstream's AI now stops by itself, but the simulation AI asks `ActivationGuard` and still paid again.
- Remove when: `ChooseCardAiTest.kohDoesNotPayAgainForTheCardItWouldChooseAnyway` and `simulationDoesNotRepeatKohsChoiceForABiggerCardWithoutAbilities` pass on upstream.

### A Background can't be the only commander
- Files: `DeckFormat.java`
- Why: such a deck passed the check.
- Remove when: `CommanderOptionsTest` passes on upstream.

### Card names resolve before the card is loaded
- Files: `CardDb.java`
- Why: with cards loaded on demand, `contains()` denied cards that had not been read yet, so deck imports lost them.
- Remove when: `DeckRecognizerLazyLoadingTest` passes on upstream.

### A card without a printing loads on demand
- Files: `StaticData.java`, `CardDb.java`
- Why: about 20 cards, such as Goblin Bruiser, are in no edition file. A full load gives them the unknown edition; loading one on demand did not, so it could be in neither a deck nor a game.
- Remove when: `CardDbLazyCardLoadingCardMockTestCase.cardWithoutAPrintingLoadsOnDemand` passes on upstream.

### A deck line can name a card with words in parentheses
- Files: `DeckRecognizer.java`
- Why: "B.O.B. (Bevy of Beebles)" was not recognised as a card name, so a deck with it was refused.
- Remove when: `DeckRecognizerTest.testCardNameEndingInParentheses` passes on upstream.

### A changed "spell or creature" target can't stay on the same spell
- Files: `ChangeTargetsEffect.java`
- Why: with Deflection on Unsubstantiate, the spell it already targeted was offered again. Lists with more zones than the stack offer a spell as its card, and the check compared only the ability (CR 115.7a).
- Remove when: `ChangeTheTargetTest.aSpellThatTargetsASpellOrCreatureNeedsAnotherTarget` passes on upstream.

### Card scripts
- Files: `wizards_staff.txt`, `hulkbuster_armor.txt`, `bilbos_ring.txt`, `mjolnir_hammer_of_thor.txt`, `viconia_nightsingers_disciple.txt`
- Why: four Equip labels read "Equip Wizard you control" and prompted "you control you control"; Viconia lost one of two keywords.
- Remove when: upstream fixes the scripts. `CardScriptLinterTest.equipRecipientsLeaveYouControlToThePrompt` covers the four Equip cards.

### AI chump blocking takes attackers in a loop
- Files: `AiBlockController.java`
- Why: it called itself once for each attacker, so a predicted combat with a few hundred attackers overflowed the stack of a host that has a small one, and the game could not go on.
- Remove when: `BasicBlockTests.chumpBlocksThousandsOfAttackersOnASmallStack` passes on upstream.

### AI doesn't weigh a transform it can't refuse
- Files: `SetStateAi.java`
- Why: for each mandatory "transform this" trigger the AI compared both faces in predicted combats and then transformed anyway. In a long game with Aang, at the Crossroads, 13 such triggers in one upkeep held the game for 66 s, outside the AI's time limit.
- Remove when: `AiTransformTriggerTest` passes on upstream.

### Stored die results and rerolled dice count for the right player
- Files: `CostRemoveStoredRoll.java`, `AbilityUtils.java`, `RollDiceEffect.java`
- Why: rerolling an opponent's Die token used its controller's reroll abilities, uninstalling one stored result erased them all, a Die copy with no results left threw while its power was computed, and a die taken over by a reroll got the wrong "third die each turn" number.
- Remove when: `StoredDiceTest` passes on upstream.

### Combat predictions work out each pair of creatures once
- Files: `RecursionGuards.java`, `ComputerUtilCombat.java`, `ComputerUtil.java`, `ComputerUtilCost.java`, `ReplayProbe.java`, `TransformPayments.java`, `AiBlockController.java`, `StaticAbilityCantAttackBlock.java`, `CombatUtil.java`, `Combat.java`, `StableCantHappenChecks.java`, `NamedDamageReplacers.java`, `CombatPredictionAnswers.java`, `StaticAbilitySources.java`, `Card.java`, `Player.java`
- Why: an attack decision predicts one enemy combat for each creature that might stay home, and each prediction asked again which creature of every pair can block or destroy the other. With 48 creatures against 40 one decision took 4.5 s on a JVM, and about seven times that in a browser. The answers (who destroys whom, `cantBlockBy`, damage and poison if unblocked, which attackers have a lure) and the board searches behind them are now shared inside `withStableCantHappenChecks()`, and those given inside a recursion guard stay there, so choices stay the same. A cost check that draws a random number can now draw it once where it drew it for each repeat.
- On sync: a card name that upstream adds to `staticReplaceDamage` in `Card.java` or `Player.java` also goes into `NamedDamageReplacers`; `AiCombatPredictionRepeatTest` fails until it does.
- Remove when: `AiCombatPredictionRepeatTest` passes on upstream.

### Combat looks up live attackers by card
- Files: `Combat.java`, `AttackingBand.java`, `AiAttackController.java`, `ComputerUtilCard.java`
- Why: every attacker insertion and blocker lookup scanned attacking bands. Building and reading 160 bands went from 25,600 band checks to zero; the 80-band timing was inconclusive. An AI attack decision with 48 Centaur Coursers against 160 Goblins took 400–501 ms CPU before and 364–368 ms after (median of each of two JVM runs). Band order and last-known lookups are preserved; adding an attacker cannot detach a member of another combat.
- Remove when: upstream has a direct live band lookup and `CombatBandLookupTest` passes there.

### AI remembers whether a creature can pay to transform
- Files: `TransformPayments.java`, `ComputerUtilCombat.java`, `AiBlockController.java`, `AiAttackController.java`
- Why: combat predictions asked this for every pair of creatures. With Aang, Swift Savior each answer predicts all blocks again, so spell and attack decisions on large boards reached the AI's time limit. Now each prediction asks once per creature, and planning that payment ignores other transforms.
- Remove when: `AiTransformPaymentTest` passes on upstream.

### The AI doesn't pay with counters of a permanent that left
- Files: `AiCostDecision.java`
- Why: with Verazol, the Split Current destroyed in response to its trigger, the AI removed counters from the old card and copied the spell. Upstream checks this for the human player, but for the AI only when another permanent's counters pay.
- Remove when: `AiCostDecisionTest` passes on upstream.

### A card without abilities can still be cast
- Files: `StaticAbilityContinuous.java`
- Why: under Yixlid Jailer, Karador, Ghost Chieftain could not cast a creature from the graveyard, because the normal spell was removed with the abilities. Upstream's #13582 keeps land plays and cleave instead of the normal spell. Aftermath goes with the abilities, though it is part of the printed spell.
- Remove when: `StaticAbilityTest` passes on upstream.

### Copies of a diving creature still dive
- Files: `CardCopyService.java`, `GameCopier.java`
- Why: the simulation AI judged attacks as if a diving creature could be blocked.
- Remove when: `GameCopierDivingTest` passes on upstream.

## Automatic mana payment

The largest patch, and the one most likely to conflict. Read the payment rule in `AGENTS.md` before extending it. Each entry goes when its tests pass with upstream's `ComputerUtilMana`; the test names say which board each one covers.

### Payment code that is ours lives in its own class
- Files: `ManaPaymentPlanning.java`, `ManaSourceAllocation.java`, `ComputerUtilMana.java`
- Why: keeps `ComputerUtilMana` close to upstream's text. `ManaPaymentPlanning` plans sacrifices, life and held-back mana before anything is tapped.
- Remove when: the entries below are gone.

### AI preferences don't limit a human payer
- Files: `ComputerUtilMana.java`, `ManaPaymentPlanning.java`
- Why: automatic payment for a human also refused what only the AI should avoid: paying life for some Phyrexian symbols or down to 0, using a card's own mana for its ability, and mana from an ability the AI has no use for.
- Remove when: `ComputerUtilManaTest` passes on upstream (`humanPays…`, `playerPays…`, `aiKeeps…`).

### Filters and Signets pay in an order that works
- Files: `ComputerUtilMana.java`, `ManaPaymentPlanning.java`
- Why: Graven Cairns, Signets and chains of them were left out, funded with the wrong land, or counted mana that can't pay the spell. Mana already floating is held for a filter only while that filter can use it. Hand-color preferences cannot demote a required filter, and the emitted activation plan funds it before using its output.
- Remove when: `ComputerUtilManaFilterTest` and `ReserveManaSourcesTest` pass on upstream.

### Lands that cost life or a card pay last
- Files: `ComputerUtilMana.java`
- Why: Ancient Tomb paid while a painless land stayed untapped, or an extra land was tapped beside it.
- Remove when: `ComputerUtilManaOrderTest` and `ComputerUtilManaTest.aSacrificeIsNotRequiredWhileTapsPay` pass on upstream.

### Sacrifice outlets pay with the permanents the plan chose
- Files: `ManaSacrifice.java`, `ComputerUtilMana.java`, `ManaPaymentPlanning.java`, `AiCostDecision.java`, `ComputerUtilCost.java`
- Why: with Phyrexian Altar or Phyrexian Tower, the check counted one permanent twice or the payment sacrificed another one than planned, and stopped half paid.
- Remove when: `ComputerUtilManaSacrificeTest`, `ManaSacrificeTest` and the sacrifice cases in `ComputerUtilManaTest` pass on upstream.

### A payment can tap different permanents through the same mana ability
- Files: `ManaTapPayment.java`, `ComputerUtilMana.java`
- Why: the estimate discarded a repeatable mana ability after one use. Its test plan now sets aside the permanents tapped for each use, without tapping them or counting them again for mana.
- Remove when: `ComputerUtilManaTapCostTest` passes on upstream.

### X sacrifices that make their own spell cheaper
- Files: `ManaPaymentPlanning.java`
- Why: Dargo and Torgaar were never offered, because the check read X as 0. Hosts call `canPayManaCostAtSomeSacrificeX()`.
- Remove when: `ComputerUtilManaSacrificeXTest` passes on upstream.

### Life pays a Phyrexian symbol when its mana is needed elsewhere
- Files: `ManaPaymentPlanning.java`, `ManaCostBeingPaid.java`, `ComputerUtilMana.java`
- Why: Dismember with two Swamps spent both on black symbols and could not pay the rest.
- Remove when: `phyrexianSymbolsArePaidWithLifeWhenTheirManaIsNeededForTheRest` passes on upstream.

### Convoke, Improvise and Waterbend creatures pay once
- Files: `CostAdjustment.java`, `ManaCostBeingPaid.java`, `ManaSourceAllocation.java`, `ComputerUtilMana.java`
- Why: a mana creature chosen for Convoke was also tapped for mana, and a two-colour creature took the symbol another needed.
- Remove when: the Convoke and Improvise cases in `ComputerUtilManaTest` pass on upstream.

### Single sources upstream counts wrongly
- Files: `ComputerUtilMana.java`
- Why: Mox Amber without a legend counted as mana (CR 106.7), Vivi Ornitier's `{0}` ability did not, and Gilded Lotus could not pay a hybrid symbol outside the player's main colours.
- Remove when: `sourceThatCanAddNoManaIsNotTapped`, `zeroCostLimitedManaPaysForDivinationOnce` and `anyColorSourcePaysAHybridSymbolOutsideTheProminentColors` pass on upstream.

### A failed payment gives everything back
- Files: `ManaRefundService.java`, `ComputerUtilMana.java`
- Why: undoing a payment that went through a Signet left its land tapped or its mana in the pool.
- Remove when: `ManaRefundServiceTest` passes on upstream.

### Undo a mana tap only after accounting for its whole output
- Files: `Card.java`, `Cost.java`, `ManaPool.java`
- Why: the undo must match every produced unit without spending any on a failed match. Otherwise a split payment can undo an activation that helped pay an irreversible cost. When the activation can be undone, refund its tap history as well as its tapped state.
- Remove when: the first-tap and mixed-use cases in `ManaRefundServiceTest` pass on upstream.

### Permanents tapped to help pay untap when the payment is taken back
- Files: `ManaRefundService.java`, `SpellAbility.java`, `CostAdjustment.java`, `GameActionUtil.java`
- Why: only creatures tapped to convoke a spell untapped. Those tapped for improvise, waterbend or the cost of an activated ability stayed tapped. `GameActionUtil.rollbackAbility()` no longer untaps the convoke record; `ManaRefundService` untaps what was tapped for the payment.
- Remove when: `TakenBackPaymentTest` passes on upstream.

## Test switches

### Test games can let the AI play cards marked `AI:RemoveDeck:All`
- Files: `CardAiHints.java`
- Why: the AI never weighs a marked card, so test games never reach the faults such cards cause. With `FORGE_AI_IGNORE_REMOVE_DECK=1` in the environment the mark is ignored. Off by default. `AiIgnoreRemoveDeckTest` covers both.
- Remove when: no test games use it.

## Guards

These keep a game alive in a state we have not reached by legal play. If the real cause turns up, fix that and delete the guard.

### Enters triggers when control changed before the check
- Files: `TriggerChangesZone.java`
- Why: the trigger looks for the card among those that entered its new controller's battlefield and throws when it isn't there. This ended a real game, but the cards that did it are unknown, and the test sets the state by hand. Upstream closed the pull request after a review found no card script that reaches this state (Card-Forge/forge#13247).
- Remove when: the cause is found and fixed where it starts.

### Turn conditions before the first turn
- Files: `SpellAbilityRestriction.java`, `SpellAbilityCondition.java`, `StaticAbility.java`
- Why: an "only during an opponent's turn" check threw when no turn had begun. A game asked about its cards in that state; how it got there is unknown.
- Remove when: the cause is found, or upstream checks for a missing turn player.

## Build

### Version held back
- Files: `pom.xml`
- Why: hosts name the version they build against, so it changes together with them.
- Remove when: a sync that also updates the hosts adopts upstream's version.
