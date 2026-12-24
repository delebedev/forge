package forge.game.staticability;

import forge.game.card.Card;

public class StaticAbilityAssignNoCombatDamage {

    public static boolean assignNoCombatDamage(final Card card) {
        for (final StaticAbility stAb : StaticAbilitySources.withModeAnd(StaticAbilityMode.AssignNoCombatDamage, card)) {
            if (!stAb.checkConditions(StaticAbilityMode.AssignNoCombatDamage)) {
                continue;
            }
            if (applyAssignNoCombatDamage(stAb, card)) {
                return true;
            }
        }
        return false;
    }

    public static boolean applyAssignNoCombatDamage(final StaticAbility stAb, final Card card) {
        if (!stAb.matchesValidParam("ValidCard", card)) {
            return false;
        }
        return true;
    }

}
