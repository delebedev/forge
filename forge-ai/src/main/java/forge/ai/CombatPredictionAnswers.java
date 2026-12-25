package forge.ai;

import java.util.ArrayList;
import java.util.List;

import forge.game.Game;
import forge.game.GameEntity;
import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.combat.Combat;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.staticability.StaticAbility;
import forge.game.staticability.StaticAbilityMode;
import forge.game.trigger.Trigger;
import forge.game.trigger.TriggerType;
import forge.game.zone.ZoneType;
import forge.util.collect.FCollection;
import forge.util.collect.FCollectionView;

/**
 * What combat predictions share while the game does not change: the keys for answers about one creature or one pair, and
 * the board searches those answers need. All of it lives inside
 * {@link forge.game.replacement.ReplacementHandler#withStableCantHappenChecks}.
 */
final class CombatPredictionAnswers {
    private CombatPredictionAnswers() { }

    /** A card by identity: a copy with other characteristics shares its card's id, and so its equals. */
    private record CardRef(Card card) {
        @Override
        public boolean equals(final Object o) {
            return o instanceof CardRef r && card == r.card;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(card);
        }
    }

    /**
     * Whether one creature of an attacker-blocker pair destroys the other. Of the combat, the answer depends on who
     * attacks, on whom this attacker attacks and on what else this blocker blocks, but not on the other blocks.
     */
    private record DestroyQuestion(Object guard, boolean attackerDies, Player ai, CardRef attacker, CardRef blocker,
            boolean withoutAbilities, boolean withoutAttackerStaticAbilities,
            List<Card> attackers, GameEntity attacked, List<Card> alsoBlocked) { }

    static Object destroys(final boolean attackerDies, final Player ai, final Card attacker, final Card blocker,
            final Combat combat, final boolean withoutAbilities, final boolean withoutAttackerStaticAbilities) {
        return new DestroyQuestion(RecursionGuards.current(), attackerDies, ai, new CardRef(attacker), new CardRef(blocker),
                withoutAbilities, withoutAttackerStaticAbilities,
                combat == null ? null : combat.getAttackers(),
                combat == null ? null : combat.getDefenderByAttacker(attacker),
                combat == null ? null : combat.getAttackersBlockedBy(blocker));
    }

    private record UnblockedKey(Object guard, CardRef attacker, Player attacked, boolean poison) { }

    static Object unblocked(final Card attacker, final Player attacked, final boolean poison) {
        return new UnblockedKey(RecursionGuards.current(), new CardRef(attacker), attacked, poison);
    }

    private record ActivatedKey(Player controller, ApiType api) { }

    /** This player's permanents that have an activated ability of this kind. */
    static List<Card> cardsWithActivated(final Player controller, final ApiType api) {
        return controller.getGame().getReplacementHandler().rememberWhileStable(new ActivatedKey(controller, api), () -> {
            final List<Card> cards = new ArrayList<>();
            for (final Card c : controller.getCardsIn(ZoneType.Battlefield)) {
                for (final SpellAbility sa : c.getSpellAbilities()) {
                    if (sa.isActivatedAbility() && sa.getApi() == api) {
                        cards.add(c);
                        break;
                    }
                }
            }
            return cards;
        });
    }

    private record CombatTriggersKey(List<ZoneType> zones) { }

    /**
     * The triggers of every card in these zones that {@link ComputerUtilCombat#combatTriggerWillTrigger} can say yes to, then those of
     * {@code extra} that are not among them. The caller must not change the list.
     */
    static FCollectionView<Trigger> combatTriggers(final Game game, final Card extra, final ZoneType... zones) {
        final FCollectionView<Trigger> board = game.getReplacementHandler().rememberWhileStable(new CombatTriggersKey(List.of(zones)), () -> {
            final FCollection<Trigger> triggers = new FCollection<>();
            for (final ZoneType zone : zones) {
                for (final Card card : game.getCardsIn(zone)) {
                    addCombatTriggers(card, triggers);
                }
            }
            return triggers;
        });
        if (extra == null) {
            return board;
        }
        final FCollection<Trigger> extras = new FCollection<>();
        addCombatTriggers(extra, extras);
        if (board.containsAll(extras)) {
            return board;
        }
        final FCollection<Trigger> all = new FCollection<>(board);
        all.addAll(extras);
        return all;
    }

    private static void addCombatTriggers(final Card card, final FCollection<Trigger> triggers) {
        for (final Trigger trigger : card.getTriggers()) {
            if (isCombatTrigger(trigger.getMode())) {
                triggers.add(trigger);
            }
        }
    }

    static boolean isCombatTrigger(final TriggerType mode) {
        return mode == TriggerType.Attacks || mode == TriggerType.AttackerUnblocked || mode == TriggerType.Blocks
                || mode == TriggerType.AttackerBlocked || mode == TriggerType.AttackerBlockedByCreature
                || mode == TriggerType.DamageDone;
    }

    private record CombatStaticsKey(List<ZoneType> zones) { }

    record CombatStatic(Card card, StaticAbility stAb, String affected) { }

    /** The continuous static abilities of cards in these zones that affect attacking, blocking or untapped cards. */
    static List<CombatStatic> combatStatics(final Game game, final ZoneType... zones) {
        return game.getReplacementHandler().rememberWhileStable(new CombatStaticsKey(List.of(zones)), () -> {
            final List<CombatStatic> statics = new ArrayList<>();
            for (final ZoneType zone : zones) {
                for (final Card card : game.getCardsIn(zone)) {
                    for (final StaticAbility stAb : card.getStaticAbilities()) {
                        final String affected = stAb.getParamOrDefault("Affected", "");
                        if (stAb.checkMode(StaticAbilityMode.Continuous) && (affected.contains("attacking")
                                || affected.contains("blocking") || affected.contains("untapped"))) {
                            statics.add(new CombatStatic(card, stAb, affected));
                        }
                    }
                }
            }
            return statics;
        });
    }
}
