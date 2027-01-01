package forge.ai.simulation;

import static org.testng.AssertJUnit.assertFalse;
import static org.testng.AssertJUnit.assertTrue;

import org.testng.annotations.Test;

import forge.game.Game;
import forge.game.card.Card;
import forge.game.card.CardCopyService;
import forge.game.combat.CombatUtil;
import forge.game.phase.PhaseType;
import forge.game.player.Player;

public class GameCopierDivingTest extends SimulationTest {

    @Test
    public void aDivingCreatureStaysUnblockableInCopies() {
        final Game game = initAndCreateGame();
        final Player p = game.getPlayers().get(1);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, p);
        final Card diver = addCard("Grizzly Bears", p);
        final Card blocker = addCard("Hill Giant", p.getOpponents().get(0));
        assertTrue(CombatUtil.canBlock(diver, blocker));
        diver.setDiving(true);
        assertFalse(CombatUtil.canBlock(diver, blocker));

        assertTrue(CardCopyService.getLKICopy(diver).isDiving());

        final GameCopier copier = new GameCopier(game);
        copier.makeCopy();
        assertFalse(CombatUtil.canBlock((Card) copier.find(diver), (Card) copier.find(blocker)));
    }
}
