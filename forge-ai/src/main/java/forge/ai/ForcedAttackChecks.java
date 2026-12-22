package forge.ai;

import forge.game.GameEntity;
import forge.game.card.Card;
import forge.game.combat.Combat;
import forge.util.AITimeoutTracker;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** Runs {@link AiAttackController}'s parallel forced-attack checks and applies their results in attacker order. */
final class ForcedAttackChecks {
    private ForcedAttackChecks() { }

    /**
     * Runs the tasks and returns their results in task order. A task that did not finish before the timeout,
     * failed, or was cancelled yields null. A cut journal records each task the timeout cancelled, and a replay
     * drops the result of each task the recorded game's timeout cancelled.
     */
    static <T> List<T> invokeAllInOrder(final ExecutorService executor, final List<Callable<T>> tasks, final long timeoutNanos) {
        final List<T> results = new ArrayList<>(Collections.nCopies(tasks.size(), null));
        final List<AITimeoutTracker.Wait> waits = new ArrayList<>();
        final List<Callable<T>> started = new ArrayList<>();
        for (final Callable<T> task : tasks) {
            final AITimeoutTracker.Wait wait = new AITimeoutTracker.Wait();
            waits.add(wait);
            started.add(() -> wait.start() ? task.call() : null);
        }
        try {
            long waitNanos = timeoutNanos;
            for (final AITimeoutTracker.Wait wait : waits) {
                waitNanos = Math.min(waitNanos, wait.nanos(timeoutNanos)); // a replay's hang bound, if any
            }
            final List<Future<T>> futures = executor.invokeAll(started, waitNanos, TimeUnit.NANOSECONDS);
            for (int i = 0; i < futures.size(); i++) {
                final Future<T> future = futures.get(i);
                if (future.isCancelled()) {
                    waits.get(i).timedOut();
                }
                if (future.isDone() && !future.isCancelled() && !waits.get(i).replayGivesUp()) {
                    try {
                        results.set(i, future.get());
                    } catch (ExecutionException e) {
                        // a failed check forces nothing, as when the task never ran
                    }
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return results;
    }

    /**
     * Adds each attacker with a non-null forced defender to combat, in attacker order.
     * @return the number of attackers added
     */
    static int addForcedAttackers(final Combat combat, final List<Card> attackers, final List<GameEntity> defenders,
            final Collection<Card> attackersLeft) {
        int added = 0;
        for (int i = 0; i < attackers.size(); i++) {
            final GameEntity defender = defenders.get(i);
            if (defender != null) {
                combat.addAttacker(attackers.get(i), defender);
                attackersLeft.remove(attackers.get(i));
                added++;
            }
        }
        return added;
    }
}
