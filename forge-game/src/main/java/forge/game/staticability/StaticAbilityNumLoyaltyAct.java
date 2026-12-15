package forge.game.staticability;

import forge.game.ability.AbilityUtils;
import forge.game.card.Card;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

/**
 * The Class StaticAbility_NumLoyaltyAct.
 *  - used to modify how many times a planeswalker may activate loyalty abilities per turn
 */
public class StaticAbilityNumLoyaltyAct {

    /**
     * Returns the number of loyalty activations left for this ability this turn.
     * Includes applicable additional activations and ignores timing and costs.
     * Returns zero for a non-loyalty ability.
     */
    public static int remainingActivations(final Card card, final SpellAbility ability) {
        if (!ability.isPwAbility()) {
            return 0;
        }
        final int used = card.getPlaneswalkerAbilityActivated();
        return Math.max(0, activationLimit(card, ability, used, true) - used);
    }

    /** Checks the loyalty limit for an ability already known to be a loyalty ability. */
    public static boolean hasRemainingActivation(final Card card, final SpellAbility ability) {
        final int used = card.getPlaneswalkerAbilityActivated();
        return used < activationLimit(card, ability, used, false);
    }

    private static int activationLimit(final Card card, final SpellAbility ability, final int used,
            final boolean countAllActivations) {
        final int baseLimit = limitIncrease(card) ? 2 : 1;
        if (used < baseLimit && !countAllActivations) {
            return baseLimit;
        }
        final int additional = additionalActivations(card, ability);
        // After the second activation, the increased limit counts only if it applied at the time.
        final int unusedIncrease = baseLimit == 2 && used >= baseLimit && !card.planeswalkerActivationLimitUsed() ? 1 : 0;
        return baseLimit + additional - unusedIncrease;
    }

    public static boolean limitIncrease(final Card card) {
        for (final Card ca : card.getGame().getCardsIn(ZoneType.STATIC_ABILITIES_SOURCE_ZONES)) {
            for (final StaticAbility stAb : ca.getStaticAbilities()) {
                if (!stAb.checkConditions(StaticAbilityMode.NumLoyaltyAct)) {
                    continue;
                }

                if (applyLimitIncrease(stAb, card)) {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean applyLimitIncrease(final StaticAbility stAb, final Card card) {
        if (!stAb.matchesValidParam("ValidCard", card)) {
            return false;
        }

        if (!stAb.hasParam("Twice")) {
            return false;
        }

        return true;
    }

    public static int additionalActivations(final Card card, final SpellAbility sa) {
        int addl = 0;
        for (final Card ca : card.getGame().getCardsIn(ZoneType.STATIC_ABILITIES_SOURCE_ZONES)) {
            for (final StaticAbility stAb : ca.getStaticAbilities()) {
                if (!stAb.checkConditions(StaticAbilityMode.NumLoyaltyAct)) {
                    continue;
                }
                if (!stAb.matchesValidParam("ValidCard", card)) {
                    continue;
                }
                if (stAb.hasParam("Additional")) {
                    if (stAb.hasParam("OnlySourceAbs")) {
                        if (!stAb.getHostCard().getEffectSourceAbility().getRootAbility().getOriginalAbility().equals(sa)) {
                            continue;
                        }
                    }
                    addl += AbilityUtils.calculateAmount(card, stAb.getParam("Additional"), stAb);
                }
            }
        }
        return addl;
    }
}
