package forge.game.trigger;

import forge.ai.AITest;
import forge.game.Game;
import forge.game.GameEndReason;
import forge.game.ability.AbilityKey;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.zone.ZoneType;
import org.testng.AssertJUnit;
import org.testng.annotations.Test;

public class MandatoryLoopTest extends AITest {

    @Test
    public void endlessMandatoryTriggersDrawTheGame() {
        Game game = initAndCreateGame();
        Player p = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, p);
        addCard("Gremlin Tamer", p);
        addCard("Secret Arcade", p);
        addCard("Night of Souls' Betrayal", p);
        game.getAction().checkStateEffects(true);

        game.getAction().moveToPlay(addCardToZone("Sterling Grove", p, ZoneType.Hand), null, AbilityKey.newMap());
        for (int i = 0; i < 1000 && !game.isGameOver(); i++) {
            game.getPhaseHandler().mainLoopStep();
        }

        AssertJUnit.assertTrue(game.isGameOver());
        AssertJUnit.assertEquals(GameEndReason.Draw, game.getOutcome().getWinCondition());
    }

    // CR 104.4b: a drain loop against a player who can't lose never ends by itself, so it is a draw
    @Test
    public void endlessLifeLossAgainstAPlayerWhoCantLoseDrawsTheGame() {
        Game game = drainLoop(true);
        AssertJUnit.assertTrue(game.isGameOver());
        AssertJUnit.assertEquals(GameEndReason.Draw, game.getOutcome().getWinCondition());
    }

    // the same loop against a player who can lose ends when their life reaches 0
    @Test
    public void lifeLossLoopAgainstAPlayerWhoCanLoseEndsTheGame() {
        Game game = drainLoop(false);
        AssertJUnit.assertTrue(game.isGameOver());
        AssertJUnit.assertEquals(GameEndReason.AllOpponentsLost, game.getOutcome().getWinCondition());
    }

    private Game drainLoop(boolean cantLose) {
        Game game = initAndCreateGame();
        Player p = game.getPlayers().get(0);
        Player opponent = game.getPlayers().get(1);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, opponent);
        if (cantLose) {
            addCard("Herald of Eternal Dawn", p);
        }
        addCard("Vito, Thorn of the Dusk Rose", opponent);
        addCard("Exquisite Blood", opponent);
        game.getAction().checkStateEffects(true);

        p.loseLife(1, false, false, null);
        for (int i = 0; i < 5000 && !game.isGameOver(); i++) {
            game.getPhaseHandler().mainLoopStep();
        }
        return game;
    }
}
