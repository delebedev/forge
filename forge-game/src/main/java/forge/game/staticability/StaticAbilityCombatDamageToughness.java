package forge.game.staticability;

import forge.game.Game;
import forge.game.card.Card;

public class StaticAbilityCombatDamageToughness {

    public static boolean combatDamageToughness(final Card card)  {
        final Game game = card.getGame();
        for (final StaticAbility stAb : StaticAbilitySources.withMode(game, StaticAbilityMode.CombatDamageToughness)) {
            if (!stAb.checkConditions(StaticAbilityMode.CombatDamageToughness)) {
                continue;
            }

            if (applyCombatDamageToughnessAbility(stAb, card)) {
                return true;
            }
        }
        return false;
    }

    public static boolean applyCombatDamageToughnessAbility(final StaticAbility stAb, final Card card) {
        if (!stAb.matchesValidParam("ValidCard", card)) {
            return false;
        }
        return true;
    }
}
