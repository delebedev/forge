package forge.game.staticability;

import forge.game.Game;
import forge.game.card.Card;

public class StaticAbilityWitherDamage {

    static public boolean isWitherDamage(Card source) {
        final Game game = source.getGame();
        for (final StaticAbility stAb : StaticAbilitySources.withMode(game, StaticAbilityMode.WitherDamage)) {
            if (!stAb.checkConditions(StaticAbilityMode.WitherDamage)) {
                continue;
            }
            if (applyWitherDamageAbility(stAb, source)) {
                return true;
            }
        }
        return false;
    }

    static public boolean applyWitherDamageAbility(StaticAbility stAb, Card source) {
        if (!stAb.matchesValidParam("ValidCard", source)) {
            return false;
        }
        return true;
    }
}
