package forge.game.card;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

import java.util.List;

import org.testng.annotations.Test;

import forge.ai.AITest;
import forge.game.Game;
import forge.game.player.Player;
import forge.game.zone.ZoneType;

/**
 * A creature's ability text lists the block restrictions other permanents put on it. When a static ability
 * updates many creatures at once, the restrictions are collected once for the batch; the text must be the
 * same as when each creature collects them itself.
 */
public class BlockRestrictionTextTest extends AITest {

    private static final String RESTRICTION = "can't block creatures you control";

    @Test
    public void batchUpdatedCreaturesShowTheSameRestrictionTextAsASingleUpdate() {
        Game game = initAndCreateGame();
        Player controller = game.getPlayers().get(1);
        Player opponent = game.getPlayers().get(0);
        addCard("Champion of Lambholt", controller);
        addCard("Goblin Chieftain", controller);
        List<Card> goblins = addCards("Raging Goblin", 5, controller);
        Card bear = addCard("Grizzly Bears", opponent);
        game.getAction().checkStaticAbilities();

        // Goblin Chieftain grants haste to every goblin: one batch updates all their views
        Card entering = addCardToZone("Raging Goblin", controller, ZoneType.Hand);
        goblins.add(game.getAction().moveToPlay(entering, null, null));

        assertNull(game.getBlockRestrictionStatics());
        for (Card goblin : goblins) {
            String shown = goblin.getView().getCurrentState().getAbilityText();
            assertTrue(shown.contains(RESTRICTION), shown);
            assertEquals(shown, goblin.getAbilityText());
        }
        assertFalse(bear.getAbilityText().contains(RESTRICTION));
    }
}
