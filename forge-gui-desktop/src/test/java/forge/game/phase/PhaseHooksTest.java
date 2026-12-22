package forge.game.phase;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

import org.testng.Assert;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import com.google.common.eventbus.Subscribe;

import forge.ai.AITest;
import forge.game.Game;
import forge.game.event.GameEvent;
import forge.game.event.GameEventAttackersDeclared;
import forge.game.event.GameEventBlockersDeclared;
import forge.game.event.GameEventCombatEnded;
import forge.game.player.Player;

/** The lifecycle hooks of PhaseHandler, in a game whose turn player attacks. */
public class PhaseHooksTest extends AITest {

    @DataProvider
    public Object[][] combatHooks() {
        return new Object[][] {
                {(BiConsumer<PhaseHandler, Runnable>) PhaseHandler::setAttackersDeclaredCompletionHook},
                {(BiConsumer<PhaseHandler, Runnable>) PhaseHandler::setBlockersDeclaredCompletionHook},
                {(BiConsumer<PhaseHandler, Runnable>) PhaseHandler::setCombatEndedCompletionHook},
        };
    }

    @Test
    public void eachCombatHookRunsOnceAfterItsEventAndBeforeTheStepCompletes() {
        final Game game = gameWithAnAttacker();
        final PhaseHandler handler = game.getPhaseHandler();
        final List<String> order = new ArrayList<>();
        game.subscribeToEvents(new CombatEvents(order));
        handler.setAttackersDeclaredCompletionHook(() -> {
            Assert.assertFalse(game.getStack().isFrozen());
            order.add("attackers hook");
        });
        handler.setBlockersDeclaredCompletionHook(() -> {
            Assert.assertFalse(game.getStack().isFrozen());
            order.add("blockers hook");
        });
        handler.setCombatEndedCompletionHook(() -> {
            Assert.assertNull(handler.getCombat());
            order.add("combat ended hook");
        });
        handler.setMainLoopStepCompletionHook(() -> {
            if (!order.isEmpty() && order.get(order.size() - 1).endsWith("hook")) {
                order.add("step");
            }
        });

        playToMain2(game);

        Assert.assertEquals(order, List.of(
                "attackers event", "attackers hook", "step",
                "blockers event", "blockers hook", "step",
                "combat ended event", "combat ended hook", "step"));
    }

    @Test(dataProvider = "combatHooks")
    public void aClearedCombatHookDoesNotRun(final BiConsumer<PhaseHandler, Runnable> setHook) {
        final Game game = gameWithAnAttacker();
        setHook.accept(game.getPhaseHandler(), () -> Assert.fail("cleared hook ran"));
        setHook.accept(game.getPhaseHandler(), null);

        playToMain2(game);
    }

    @Test(dataProvider = "combatHooks")
    public void aCombatHookFailureEscapesBeforeTheStepCompletes(final BiConsumer<PhaseHandler, Runnable> setHook) {
        final Game game = gameWithAnAttacker();
        final PhaseHandler handler = game.getPhaseHandler();
        final IllegalStateException failure = new IllegalStateException("hook failure");
        final int[] steps = {0};
        handler.setMainLoopStepCompletionHook(() -> steps[0]++);
        setHook.accept(handler, () -> {
            steps[0] = 0;
            throw failure;
        });

        Assert.assertSame(Assert.expectThrows(IllegalStateException.class, () -> playToMain2(game)), failure);
        Assert.assertEquals(steps[0], 0);
    }

    @Test
    public void theLoopStartHookRunsOnceBeforeTheFirstStep() {
        final Game game = gameWithAnAttacker();
        final PhaseHandler handler = game.getPhaseHandler();
        final List<String> order = new ArrayList<>();
        final IllegalStateException stop = new IllegalStateException("stop");
        handler.setMainGameLoopStartedHook(() -> order.add("start"));
        handler.setMainLoopStepCompletionHook(() -> {
            order.add("step");
            if (order.size() == 3) {
                throw stop;
            }
        });

        Assert.assertSame(Assert.expectThrows(IllegalStateException.class, handler::mainGameLoop), stop);
        Assert.assertEquals(order, List.of("start", "step", "step"));
    }

    private Game gameWithAnAttacker() {
        final Game game = initAndCreateGame();
        final Player attacker = game.getPlayers().get(1);
        addCards("Grizzly Bears", 3, attacker).forEach(c -> c.setSickness(false));
        for (final Player p : game.getPlayers()) {
            fillLibrary(p, 5);
        }
        return game;
    }

    private static void playToMain2(final Game game) {
        for (int i = 0; i < 200 && !game.getPhaseHandler().is(PhaseType.MAIN2); i++) {
            game.getPhaseHandler().mainLoopStep();
        }
        Assert.assertTrue(game.getPhaseHandler().is(PhaseType.MAIN2));
    }

    public static class CombatEvents {
        private final List<String> order;

        CombatEvents(final List<String> order) {
            this.order = order;
        }

        @Subscribe
        public void receive(final GameEvent event) {
            if (event instanceof GameEventAttackersDeclared) {
                order.add("attackers event");
            } else if (event instanceof GameEventBlockersDeclared) {
                order.add("blockers event");
            } else if (event instanceof GameEventCombatEnded) {
                order.add("combat ended event");
            }
        }
    }
}
