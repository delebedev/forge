package forge.game;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

import java.util.List;

import org.testng.annotations.Test;

import forge.ai.AITest;
import forge.game.card.Card;
import forge.game.keyword.Keyword;
import forge.game.zone.ZoneType;

public class GameStateFaceDownTest extends AITest {

    private Card loadFaceDownBears(String modifier) {
        Game game = initAndCreateGame();
        GameState state = new GameState();
        state.parse(List.of(
                "turn=1",
                "activeplayer=human",
                "activephase=MAIN1",
                "humanlife=20",
                "ailife=20",
                "humanbattlefield=Grizzly Bears|" + modifier));
        state.applyGameOnThread(game);
        Card bears = game.getCardsIn(ZoneType.Battlefield).getFirst();
        bears.getFacedownImageKey();
        bears.getView();
        return bears;
    }

    @Test
    public void aPlainFaceDownPuzzleCardLoads() {
        Card bears = loadFaceDownBears("FaceDown");

        assertTrue(bears.isFaceDown());
    }

    @Test
    public void aCloakedPuzzleCardLoadsFaceDownAndCloaked() {
        Card bears = loadFaceDownBears("FaceDown:Cloaked");

        assertTrue(bears.isFaceDown());
        assertTrue(bears.isCloaked());
        assertTrue(bears.hasKeyword(Keyword.WARD));
        assertEquals(bears.getNetPower(), 2);
        assertEquals(bears.getNetToughness(), 2);
    }

    @Test
    public void aManifestedPuzzleCardLoadsFaceDownAndManifested() {
        Card bears = loadFaceDownBears("FaceDown:Manifested");

        assertTrue(bears.isFaceDown());
        assertTrue(bears.isManifested());
        assertFalse(bears.hasKeyword(Keyword.WARD));
        assertEquals(bears.getNetPower(), 2);
        assertEquals(bears.getNetToughness(), 2);
    }
}
