package forge.game;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

import java.util.Collections;
import java.util.List;

import org.testng.annotations.Test;

import forge.ai.AITest;
import forge.game.card.Card;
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

        assertNull(game.getBlockRestrictionSnapshot());
        for (Card goblin : goblins) {
            String shown = goblin.getView().getCurrentState().getAbilityText();
            assertTrue(shown.contains(RESTRICTION), shown);
            assertEquals(shown, goblin.getAbilityText());
        }
        assertFalse(bear.getAbilityText().contains(RESTRICTION));
    }

    @Test
    public void abilityTextReadsTheBatchSnapshot() {
        Game game = initAndCreateGame();
        Player controller = game.getPlayers().get(1);
        addCard("Champion of Lambholt", controller);
        Card goblin = addCard("Raging Goblin", controller);
        game.getAction().checkStaticAbilities();
        assertTrue(goblin.getAbilityText().contains(RESTRICTION));

        // inside a batch the text comes from the snapshot, not from a fresh scan of the game
        game.setBlockRestrictionStatics(Collections.emptyList());
        try {
            assertFalse(goblin.getAbilityText().contains(RESTRICTION));
        } finally {
            game.setBlockRestrictionStatics(null);
        }
    }

    @Test
    public void aBatchCollectsTheRestrictionsOnce() {
        Game game = initAndCreateGame();
        Player controller = game.getPlayers().get(1);
        addCard("Champion of Lambholt", controller);
        addCard("Goblin Chieftain", controller);
        addCards("Raging Goblin", 5, controller);
        game.getAction().checkStaticAbilities();

        // the entering goblin makes Goblin Chieftain update every goblin's keywords in one batch
        Card entering = addCardToZone("Raging Goblin", controller, ZoneType.Hand);
        int before = game.getBlockRestrictionScans();
        game.getAction().moveToPlay(entering, null, null);
        int scans = game.getBlockRestrictionScans() - before;
        // collecting per creature would scan at least once for each of the six goblins
        assertTrue(scans < 6, "ability text collected the restrictions " + scans + " times");
    }
}
