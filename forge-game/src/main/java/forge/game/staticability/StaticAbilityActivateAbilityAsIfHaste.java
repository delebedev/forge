/*
 * Forge: Play Magic: the Gathering.
 * Copyright (C) 2011  Forge Team
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package forge.game.staticability;

import java.util.ArrayList;
import java.util.List;

import forge.game.Game;
import forge.game.card.Card;
import forge.game.zone.ZoneType;

/**
 * The Class StaticAbility_ActivateAbilityAsIfHaste.
 *  - used to allow cards to activate abilities as if they had haste
 */
public class StaticAbilityActivateAbilityAsIfHaste {

    public static boolean canActivate(final Card card) {
        for (final StaticAbility stAb : activeAbilities(card.getGame())) {
            if (applyCanActivateAbility(stAb, card)) {
                return true;
            }
        }
        return false;
    }

    private static final Object ACTIVE_ABILITIES = new Object();

    // the same for every card asked about: a payability probe asks once per summoning-sick mana source
    private static List<StaticAbility> activeAbilities(final Game game) {
        return game.getReplacementHandler().rememberWhileStable(ACTIVE_ABILITIES, () -> {
            final List<StaticAbility> result = new ArrayList<>();
            for (final Card ca : game.getCardsIn(ZoneType.STATIC_ABILITIES_SOURCE_ZONES)) {
                for (final StaticAbility stAb : ca.getStaticAbilities()) {
                    if (stAb.checkConditions(StaticAbilityMode.ActivateAbilityAsIfHaste)) {
                        result.add(stAb);
                    }
                }
            }
            return result;
        });
    }

    private static boolean applyCanActivateAbility(final StaticAbility stAb, final Card card) {
        if (!stAb.matchesValidParam("ValidCard", card)) {
            return false;
        }

        return true;
    }
}
