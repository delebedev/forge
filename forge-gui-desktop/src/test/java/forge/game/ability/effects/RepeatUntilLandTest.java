package forge.game.ability.effects;

import org.testng.annotations.Test;

import forge.ai.AITest;
import forge.game.Game;
import forge.game.ability.AbilityUtils;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

import static org.testng.Assert.assertEquals;

/**
 * Rally the Horde exiles three cards at a time until the third is a land. It also ends when the
 * library runs out, and every nonland card exiled counts for a Warrior. Each letter of a library
 * is a card, top first: L is a land, N is not.
 */
public class RepeatUntilLandTest extends AITest {

    private void assertRally(String library, int warriors, int cardsLeft) {
        Game game = initAndCreateGame();
        Player p = game.getPlayers().get(1);
        for (char c : library.toCharArray()) {
            addCardToZone(c == 'L' ? "Forest" : "Runeclaw Bear", p, ZoneType.Library);
        }
        Card rally = addCardToZone("Rally the Horde", p, ZoneType.Hand);
        game.getAction().checkStateEffects(true);

        SpellAbility sa = rally.getFirstSpellAbility();
        sa.setActivatingPlayer(p);
        AbilityUtils.resolve(sa);

        assertEquals(countCardsWithName(game, "Warrior Token"), warriors, "Warriors for " + library);
        assertEquals(p.getCardsIn(ZoneType.Library).size(), cardsLeft, "cards left of " + library);
    }

    @Test(timeOut = 10000)
    public void aLandThirdEndsTheProcess() {
        assertRally("NNLN", 2, 1);
    }

    @Test(timeOut = 10000)
    public void aNonlandThirdIsCounted() {
        assertRally("NNNNNLN", 5, 1);
    }

    @Test(timeOut = 10000)
    public void fourNonlandCardsAreAllExiled() {
        assertRally("NNNN", 4, 0);
    }

    @Test(timeOut = 10000)
    public void anExactMultipleOfThreeEndsWithTheLibrary() {
        assertRally("NNNNNN", 6, 0);
    }

    @Test(timeOut = 10000)
    public void fewerThanThreeCardsEndWithTheLibrary() {
        assertRally("NN", 2, 0);
    }

    @Test(timeOut = 10000)
    public void anEmptyLibraryMakesNoWarriors() {
        assertRally("", 0, 0);
    }
}
