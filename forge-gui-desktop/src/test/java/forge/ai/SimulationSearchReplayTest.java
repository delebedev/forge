package forge.ai;

import java.util.List;

import org.testng.Assert;
import org.testng.annotations.Test;

import forge.ai.simulation.FlatMonteCarloPicker;
import forge.ai.simulation.StormSolver;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.combat.Combat;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.util.AITimeoutTracker;

/** The simulation searches budget their time on the system clock, so a replay that runs one must be marked. */
public class SimulationSearchReplayTest extends AITest {
    private void assertMarksReplay(final Runnable search) {
        AITimeoutTracker.replayCuts(c -> { }, new long[0]);
        try {
            Assert.assertFalse(AITimeoutTracker.replayReadUnjournaledClock());
            search.run();
            Assert.assertTrue(AITimeoutTracker.replayReadUnjournaledClock());
        } finally {
            AITimeoutTracker.stopJournal();
        }
    }

    private Player aiInMain() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(1);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        return ai;
    }

    private static FlatMonteCarloPicker.Config config(final Player ai) {
        return FlatMonteCarloPicker.Config.fromProfile(((PlayerControllerAi) ai.getController()).getAi(), ai);
    }

    @Test
    public void choosingAPlay() {
        final Player ai = aiInMain();
        assertMarksReplay(() -> FlatMonteCarloPicker.choose(ai, List.of(), config(ai), null));
    }

    @Test
    public void choosingAnAttack() {
        final Player ai = aiInMain();
        final Combat combat = new Combat(ai);
        for (final Card c : addCards("Grizzly Bears", 2, ai)) {
            c.setSickness(false);
            combat.addAttacker(c, ai.getSingleOpponent());
        }
        final FlatMonteCarloPicker.Config cfg = config(ai);
        cfg.budgetNanos = 1;
        assertMarksReplay(() -> FlatMonteCarloPicker.chooseAttack(ai, combat, cfg));
    }

    @Test
    public void solvingAStormTurn() {
        final Player ai = aiInMain();
        assertMarksReplay(() -> StormSolver.solve(ai, null, 1, 0));
    }
}
