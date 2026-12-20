package forge.ai;

import forge.game.Game;
import forge.game.GameEntity;
import forge.game.card.Card;
import forge.game.combat.Combat;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.util.AITimeoutTracker;
import org.testng.AssertJUnit;
import org.testng.annotations.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public class AiAttackControllerOrderTest extends AITest {

    @Test
    public void forcedAttackersEnterCombatInAttackerOrderWhenTasksFinishInReverse() throws Exception {
        Game game = initAndCreateGame();
        Player attacker = game.getPlayers().get(1);
        Player defender = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, attacker);
        List<Card> attackers = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            Card bears = addCard("Grizzly Bears", attacker);
            bears.setSickness(false);
            attackers.add(bears);
        }
        game.getAction().checkStateEffects(true);

        // each task waits for the task after it, so they finish last-to-first
        List<CountDownLatch> finished = new ArrayList<>();
        for (int i = 0; i < attackers.size(); i++) {
            finished.add(new CountDownLatch(1));
        }
        List<Integer> completionOrder = new ArrayList<>();
        List<Callable<GameEntity>> tasks = new ArrayList<>();
        for (int i = 0; i < attackers.size(); i++) {
            final int index = i;
            tasks.add(() -> {
                if (index + 1 < finished.size()) {
                    finished.get(index + 1).await(10, TimeUnit.SECONDS);
                }
                synchronized (completionOrder) {
                    completionOrder.add(index);
                }
                finished.get(index).countDown();
                return defender;
            });
        }

        ExecutorService executor = Executors.newFixedThreadPool(attackers.size());
        List<GameEntity> defenders;
        try {
            defenders = AiAttackController.invokeAllInOrder(executor, tasks, TimeUnit.SECONDS.toNanos(30));
        } finally {
            executor.shutdownNow();
        }
        AssertJUnit.assertEquals(List.of(2, 1, 0), completionOrder);

        Combat combat = new Combat(attacker);
        List<Card> attackersLeft = new ArrayList<>(attackers);
        int added = AiAttackController.addForcedAttackers(combat, attackers, defenders, attackersLeft);

        AssertJUnit.assertEquals(3, added);
        AssertJUnit.assertEquals(attackers, new ArrayList<>(combat.getAttackers()));
        AssertJUnit.assertTrue(attackersLeft.isEmpty());
    }

    @Test
    public void resultsComeBackInTaskOrderWhenTasksFinishInReverse() {
        final int count = 4;
        List<CountDownLatch> finished = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            finished.add(new CountDownLatch(1));
        }
        List<Integer> completionOrder = new ArrayList<>();
        List<Callable<Integer>> tasks = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            final int index = i;
            tasks.add(() -> {
                if (index + 1 < count) {
                    finished.get(index + 1).await(10, TimeUnit.SECONDS);
                }
                synchronized (completionOrder) {
                    completionOrder.add(index);
                }
                finished.get(index).countDown();
                return index;
            });
        }

        ExecutorService executor = Executors.newFixedThreadPool(count);
        List<Integer> results;
        try {
            results = AiAttackController.invokeAllInOrder(executor, tasks, TimeUnit.SECONDS.toNanos(30));
        } finally {
            executor.shutdownNow();
        }

        AssertJUnit.assertEquals(List.of(3, 2, 1, 0), completionOrder);
        AssertJUnit.assertEquals(List.of(0, 1, 2, 3), results);
    }

    @Test
    public void unfinishedTasksForceNoAttack() {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        List<Callable<String>> tasks = List.of(() -> "done", () -> {
            Thread.sleep(TimeUnit.SECONDS.toMillis(30));
            return "late";
        });
        List<String> results;
        try {
            results = AiAttackController.invokeAllInOrder(executor, tasks, TimeUnit.MILLISECONDS.toNanos(200));
        } finally {
            executor.shutdownNow();
        }
        AssertJUnit.assertEquals("done", results.get(0));
        AssertJUnit.assertNull(results.get(1));
    }

    @Test
    public void aReplayDropsWhatTheRecordedTimeoutCancelled() {
        // the late task runs no check, so only the pool's timeout cuts it: the journal must record that
        final CountDownLatch release = new CountDownLatch(1);
        final List<Callable<String>> tasks = List.of(() -> "done", () -> {
            release.await(30, TimeUnit.SECONDS);
            return "late";
        });
        final List<Long> cuts = new ArrayList<>();
        ExecutorService executor = Executors.newSingleThreadExecutor();
        AITimeoutTracker.journalCuts(cuts::add);
        try {
            AssertJUnit.assertEquals(Arrays.asList("done", null),
                    AiAttackController.invokeAllInOrder(executor, tasks, TimeUnit.MILLISECONDS.toNanos(200)));
            AssertJUnit.assertEquals("the late task's timeout, after it started", List.of(4L), cuts);

            // the replay waits for the late task, which finishes on a faster machine, and still drops it
            release.countDown();
            AITimeoutTracker.replayCuts(c -> AssertJUnit.fail("a replay records no cuts"), new long[] {4});
            AssertJUnit.assertEquals(Arrays.asList("done", null),
                    AiAttackController.invokeAllInOrder(executor, tasks, AITimeoutTracker.waitNanos(0)));
            AITimeoutTracker.replayCuts(c -> { }, new long[0]);
            AssertJUnit.assertEquals(List.of("done", "late"),
                    AiAttackController.invokeAllInOrder(executor, tasks, AITimeoutTracker.waitNanos(0)));
        } finally {
            AITimeoutTracker.stopJournal();
            executor.shutdownNow();
        }
    }
}
