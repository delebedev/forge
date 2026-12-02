package forge.game.spellability;

import static org.testng.AssertJUnit.assertFalse;
import static org.testng.AssertJUnit.assertNull;

import org.testng.annotations.Test;

import forge.ai.AITest;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.zone.ZoneType;

public class SpellAbilityRestrictionTest extends AITest {

    @Test
    public void opponentTurnSpellIsNotPlayableBeforeTheFirstTurn() {
        final Game game = createGameBeforeFirstTurn();
        final Player player = game.getPlayers().get(0);
        final Card gambit = addCardToZone("Illusionist's Gambit", player, ZoneType.Hand);
        final SpellAbility spell = gambit.getFirstSpellAbility();
        spell.setActivatingPlayer(player);

        assertNull(game.getPhaseHandler().getPlayerTurn());
        assertFalse(spell.getRestrictions().checkTimingRestrictions(gambit, spell));
        assertFalse(spell.canPlay());
    }
}
