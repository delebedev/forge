package forge.util;

import org.testng.Assert;
import org.testng.annotations.Test;

import java.util.concurrent.TimeUnit;

public class AITimeoutTrackerTest {
    private static final long SEC = TimeUnit.SECONDS.toNanos(1);

    @Test
    public void checkIsNoOpWhenNotArmed() {
        AITimeoutTracker.check();
        Assert.assertEquals(AITimeoutTracker.remainingNanos(), Long.MAX_VALUE);
    }

    @Test(expectedExceptions = AITimeoutTracker.Expired.class)
    public void checkThrowsAfterDeadline() {
        final Object t = AITimeoutTracker.arm(System.nanoTime() - 1, false);
        try {
            AITimeoutTracker.check();
        } finally {
            AITimeoutTracker.disarm(t);
        }
    }

    @Test
    public void disarmRestoresPreviousState() {
        final Object t = AITimeoutTracker.arm(System.nanoTime() - 1, false);
        AITimeoutTracker.disarm(t);
        AITimeoutTracker.check(); // must not throw
    }

    @Test
    public void nestedArmCanOnlyTighten() {
        final long now = System.nanoTime();
        final Object outer = AITimeoutTracker.arm(now + 10 * SEC, false);
        final Object inner = AITimeoutTracker.arm(now + 60 * SEC, false);
        try {
            Assert.assertTrue(AITimeoutTracker.remainingNanos() <= 10 * SEC);
        } finally {
            AITimeoutTracker.disarm(inner);
            AITimeoutTracker.disarm(outer);
        }
        Assert.assertEquals(AITimeoutTracker.remainingNanos(), Long.MAX_VALUE);
    }

    @Test
    public void interruptIsHonouredOnlyWhenRequested() {
        final Object t = AITimeoutTracker.arm(System.nanoTime() + 10 * SEC, true);
        Thread.currentThread().interrupt();
        try {
            AITimeoutTracker.check();
            Assert.fail("expected Expired");
        } catch (AITimeoutTracker.Expired expected) {
            // ok
        } finally {
            Thread.interrupted(); // clear the flag for other tests
            AITimeoutTracker.disarm(t);
        }
    }

    @Test
    public void unarmedCallerGetsABoundedWait() {
        Assert.assertTrue(AITimeoutTracker.remainingNanos(910L, 5 * SEC) <= 5 * SEC);
    }

    @Test
    public void barIsHiddenBeforeShowThresholdAndAfterEnd() {
        AITimeoutTracker.begin(911, 10 * SEC);
        Assert.assertTrue(AITimeoutTracker.isActive(911));
        Assert.assertTrue(AITimeoutTracker.getRemainingFraction(911) < 0f);
        AITimeoutTracker.end(911);
        Assert.assertFalse(AITimeoutTracker.isActive(911));
    }

    @Test
    public void leakedSessionDoesNotPoisonNextOne() throws Exception {
        final long old = AITimeoutTracker.staleGraceNanos;
        AITimeoutTracker.staleGraceNanos = TimeUnit.MILLISECONDS.toNanos(50);
        try {
            AITimeoutTracker.begin(912, TimeUnit.MILLISECONDS.toNanos(10)); // never ended
            Thread.sleep(150);
            AITimeoutTracker.begin(912, 5 * SEC);
            try {
                Assert.assertTrue(AITimeoutTracker.deadlineNanos(912, 0) - System.nanoTime() > 4 * SEC);
            } finally {
                AITimeoutTracker.end(912);
            }
        } finally {
            AITimeoutTracker.staleGraceNanos = old;
        }
    }

    @Test
    public void workerThreadStopsAtDeadline() throws Exception {
        final long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(100);
        final boolean[] stopped = {false};
        final Thread w = new Thread(() -> {
            final Object t = AITimeoutTracker.arm(deadline, true);
            try {
                while (true) { AITimeoutTracker.check(); }
            } catch (AITimeoutTracker.Expired e) {
                stopped[0] = true;
            } finally {
                AITimeoutTracker.disarm(t);
            }
        });
        w.start();
        w.join(2000);
        Assert.assertTrue(stopped[0], "busy loop with check() must abort at the deadline");
    }

    @Test
    public void sessionsOfDifferentGamesDoNotShareDeadlinesOrBars() {
        // every game numbers its players from 0: same player id, different game
        final long a = AITimeoutTracker.key(7001, 0);
        final long b = AITimeoutTracker.key(7002, 0);
        Assert.assertNotEquals(a, b);
        AITimeoutTracker.begin(a, 10 * SEC);
        try {
            Assert.assertTrue(AITimeoutTracker.isActive(a));
            Assert.assertFalse(AITimeoutTracker.isActive(b), "a session in game 1 must not be visible in game 2");
            Assert.assertTrue(AITimeoutTracker.deadlineNanos(b, 1 * SEC) - System.nanoTime() <= 1 * SEC,
                    "game 2 must get its own fallback deadline, not game 1's");
        } finally {
            AITimeoutTracker.end(a);
        }
    }

    @Test
    public void idleSlotsArePurgedAndKeysStayUsable() {
        for (int g = 0; g < 500; g++) { // many finished games
            final long k = AITimeoutTracker.key(8000 + g, 1);
            AITimeoutTracker.begin(k, 5 * SEC);
            AITimeoutTracker.end(k);
        }
        final long live = AITimeoutTracker.key(9000, 1);
        AITimeoutTracker.begin(live, 5 * SEC);
        try {
            Assert.assertTrue(AITimeoutTracker.isActive(live));
        } finally {
            AITimeoutTracker.end(live);
        }
    }

    @Test
    public void expiredSessionIsReportedOnceWithOutermostDecision() throws InterruptedException {
        final java.util.List<String> reports = new java.util.ArrayList<>();
        AITimeoutTracker.setExpiryListener((game, player, decision, elapsed, timeout) ->
                reports.add(game + "/" + player + "/" + decision + "/" + (elapsed >= timeout)));
        final long key = AITimeoutTracker.key(77, 1);
        try {
            AITimeoutTracker.begin(key, TimeUnit.MILLISECONDS.toNanos(5), AITimeoutTracker.Decision.SPELL);
            AITimeoutTracker.begin(key, 10 * SEC, AITimeoutTracker.Decision.ATTACK);
            Thread.sleep(20);
            AITimeoutTracker.end(key);
            Assert.assertTrue(reports.isEmpty(), "a nested end() closes no session");
            AITimeoutTracker.end(key);
        } finally {
            AITimeoutTracker.setExpiryListener(null);
        }
        Assert.assertEquals(reports, java.util.List.of("77/1/SPELL/true"));
    }

    @Test
    public void failingListenerDoesNotEscapeEnd() throws InterruptedException {
        AITimeoutTracker.setExpiryListener((game, player, decision, elapsed, timeout) -> {
            throw new IllegalStateException("listener failure");
        });
        final long key = AITimeoutTracker.key(79, 1);
        try {
            AITimeoutTracker.begin(key, TimeUnit.MILLISECONDS.toNanos(1), AITimeoutTracker.Decision.ATTACK);
            Thread.sleep(5);
            AITimeoutTracker.end(key);
        } finally {
            AITimeoutTracker.setExpiryListener(null);
        }
        Assert.assertFalse(AITimeoutTracker.isActive(key));
    }

    @Test
    public void sessionEndingBeforeDeadlineIsNotReported() {
        final java.util.List<String> reports = new java.util.ArrayList<>();
        AITimeoutTracker.setExpiryListener((game, player, decision, elapsed, timeout) -> reports.add("expired"));
        final long key = AITimeoutTracker.key(78, 1);
        try {
            AITimeoutTracker.begin(key, 10 * SEC, AITimeoutTracker.Decision.BLOCK);
            AITimeoutTracker.end(key);
        } finally {
            AITimeoutTracker.setExpiryListener(null);
        }
        Assert.assertTrue(reports.isEmpty());
    }

    @Test
    public void journalNumbersArmedChecksAndRecordsTheOnesTheClockCuts() {
        final java.util.List<Long> cuts = new java.util.ArrayList<>();
        AITimeoutTracker.journalCuts(cuts::add);
        try {
            AITimeoutTracker.check(); // not armed: not numbered
            final Object live = AITimeoutTracker.arm(System.nanoTime() + 10 * SEC, false);
            AITimeoutTracker.check();
            AITimeoutTracker.check();
            AITimeoutTracker.disarm(live);
            final Object late = AITimeoutTracker.arm(System.nanoTime() - 1, false);
            try {
                AITimeoutTracker.check();
                Assert.fail("expected Expired");
            } catch (AITimeoutTracker.Expired expected) {
                // ok
            } finally {
                AITimeoutTracker.disarm(late);
            }
            Assert.assertEquals(cuts, java.util.List.of(3L));
        } finally {
            AITimeoutTracker.stopJournal();
        }
    }

    @Test
    public void replayCutsTheScriptedChecksAndNeverReadsTheClock() {
        final java.util.List<Long> cuts = new java.util.ArrayList<>();
        AITimeoutTracker.replayCuts(cuts::add, new long[] {2});
        try {
            final Object late = AITimeoutTracker.arm(System.nanoTime() - 1, false);
            try {
                AITimeoutTracker.check(); // past its deadline, but the recorded game was not cut here
                Assert.assertEquals(AITimeoutTracker.remainingNanos(), Long.MAX_VALUE);
                Assert.assertEquals(AITimeoutTracker.remainingNanos(0, SEC), Long.MAX_VALUE);
                try {
                    AITimeoutTracker.check();
                    Assert.fail("the recorded cut must repeat");
                } catch (AITimeoutTracker.Expired expected) {
                    // ok
                }
                AITimeoutTracker.liveCuts();
                try {
                    AITimeoutTracker.check();
                    Assert.fail("live again: the clock cuts");
                } catch (AITimeoutTracker.Expired expected) {
                    // ok
                }
            } finally {
                AITimeoutTracker.disarm(late);
            }
            Assert.assertEquals(cuts, java.util.List.of(3L));
            Assert.assertFalse(AITimeoutTracker.replayingCuts());
        } finally {
            AITimeoutTracker.stopJournal();
        }
    }

    @Test
    public void aRestoredGameRepeatsItsLaterCutsUnderTheSameNumbers() {
        final java.util.List<Long> cuts = new java.util.ArrayList<>();
        AITimeoutTracker.journalCuts(cuts::add);
        final Object late = AITimeoutTracker.arm(AITimeoutTracker.nanoTime() - SEC, false);
        try {
            Assert.assertThrows(AITimeoutTracker.Expired.class, AITimeoutTracker::check); // number 1, before the copy
            AITimeoutTracker.replayCutsFromHere(new long[] {1, 3});
            AITimeoutTracker.check(); // number 2: the clock no longer cuts
            Assert.assertThrows(AITimeoutTracker.Expired.class, AITimeoutTracker::check);
            AITimeoutTracker.liveCuts();
            Assert.assertThrows(AITimeoutTracker.Expired.class, AITimeoutTracker::check);
            Assert.assertEquals(cuts, java.util.List.of(1L, 4L), "a repeated cut is not recorded again");

            AITimeoutTracker.replayCutsFromHere(new long[0]);
            AITimeoutTracker.markUnjournaledSearch();
            AITimeoutTracker.liveCuts();
            AITimeoutTracker.replayCutsFromHere(new long[0]);
            Assert.assertFalse(AITimeoutTracker.replayReadUnjournaledClock(), "an earlier replay's mark is gone");
        } finally {
            AITimeoutTracker.disarm(late);
            AITimeoutTracker.stopJournal();
        }
        Assert.assertThrows(IllegalStateException.class, () -> AITimeoutTracker.replayCutsFromHere(new long[0]));
    }

    @Test
    public void aScaledClockCutsTheLimitSoonerAndAReplayNeverSeesIt() {
        final Object t = AITimeoutTracker.arm(AITimeoutTracker.nanoTime() + 15 * SEC, false);
        try {
            AITimeoutTracker.scaleClock(1_000_000_000L);
            Assert.assertThrows(AITimeoutTracker.Expired.class, () -> {
                for (int i = 0; i < 1_000_000; i++) {
                    AITimeoutTracker.check();
                }
            });
            AITimeoutTracker.replayCuts(c -> { }, new long[0]);
            AITimeoutTracker.check(); // a replay cuts only its script, however fast the clock runs
            Assert.assertEquals(AITimeoutTracker.remainingNanos(), Long.MAX_VALUE);
        } finally {
            AITimeoutTracker.stopJournal();
            AITimeoutTracker.scaleClock(1);
            AITimeoutTracker.disarm(t);
        }
    }

    @Test
    public void anUnjournaledSearchMarksTheReplayForTheHostToEnd() {
        AITimeoutTracker.journalCuts(c -> { });
        AITimeoutTracker.markUnjournaledSearch(); // live: nothing to mark
        Assert.assertFalse(AITimeoutTracker.replayReadUnjournaledClock());
        AITimeoutTracker.replayCuts(c -> { }, new long[0]);
        try {
            Assert.assertFalse(AITimeoutTracker.replayReadUnjournaledClock());
            AITimeoutTracker.markUnjournaledSearch();
            Assert.assertTrue(AITimeoutTracker.replayReadUnjournaledClock(), "a replay that searched may be another game");
            AITimeoutTracker.liveCuts();
            Assert.assertTrue(AITimeoutTracker.replayReadUnjournaledClock(), "the mark outlasts the replay for the host");
        } finally {
            AITimeoutTracker.stopJournal();
        }
    }

    @Test
    public void aWaitThatGaveUpLiveIsGivenUpInTheReplay() {
        final java.util.List<Long> cuts = new java.util.ArrayList<>();
        AITimeoutTracker.journalCuts(cuts::add);
        try {
            final AITimeoutTracker.Wait before = new AITimeoutTracker.Wait(); // numbers 1 and 2
            final AITimeoutTracker.Wait after = new AITimeoutTracker.Wait(); // numbers 3 and 4
            final AITimeoutTracker.Wait kept = new AITimeoutTracker.Wait(); // numbers 5 and 6
            before.timedOut(); // gave up before its work started
            Assert.assertFalse(before.start(), "work that starts after its wait gave up does not run");
            Assert.assertTrue(after.start());
            after.timedOut(); // gave up while it ran
            Assert.assertTrue(kept.start());
            Assert.assertEquals(cuts, java.util.List.of(1L, 4L));
            Assert.assertFalse(kept.replayGivesUp(), "live, the clock decides");
            Assert.assertEquals(kept.nanos(7), 7, "live, a wait waits what the clock leaves");

            AITimeoutTracker.replayCuts(c -> Assert.fail("a replay records no cuts"), new long[] {1, 4});
            final AITimeoutTracker.Wait replayBefore = new AITimeoutTracker.Wait();
            final AITimeoutTracker.Wait replayAfter = new AITimeoutTracker.Wait();
            final AITimeoutTracker.Wait replayKept = new AITimeoutTracker.Wait();
            Assert.assertFalse(replayBefore.start(), "work the recorded game never started does not run");
            Assert.assertTrue(replayBefore.replayGivesUp());
            Assert.assertTrue(replayAfter.start(), "work the recorded game started runs to its recorded cut");
            Assert.assertTrue(replayAfter.replayGivesUp());
            Assert.assertTrue(replayKept.start());
            Assert.assertFalse(replayKept.replayGivesUp());
            Assert.assertEquals(replayKept.nanos(0), Long.MAX_VALUE, "a replay waits for the work, not the clock");
            Assert.assertTrue(replayAfter.nanos(0) < Long.MAX_VALUE, "but not forever for work the recorded wait gave up");
            Assert.assertFalse(AITimeoutTracker.replayReadUnjournaledClock());
            replayAfter.timedOut();
            Assert.assertTrue(AITimeoutTracker.replayReadUnjournaledClock(), "a replay whose wait gave up is marked");
        } finally {
            AITimeoutTracker.stopJournal();
        }
    }

    @Test
    public void workOutsideTheJournalLeavesItsNumbersAndCuts() {
        final java.util.List<Long> cuts = new java.util.ArrayList<>();
        AITimeoutTracker.journalCuts(cuts::add);
        final Object t = AITimeoutTracker.arm(AITimeoutTracker.nanoTime() - 1, false);
        try {
            final long advice = AITimeoutTracker.outsideJournal(() -> {
                Assert.assertThrows(AITimeoutTracker.Expired.class, AITimeoutTracker::check); // cut by the clock alone
                return 7L;
            });
            Assert.assertEquals(advice, 7L);
            Assert.assertTrue(cuts.isEmpty(), "work outside the journal records no cut");
            Assert.assertThrows(AITimeoutTracker.Expired.class, AITimeoutTracker::check);
            Assert.assertEquals(cuts, java.util.List.of(1L), "the game's next check is still number 1");
        } finally {
            AITimeoutTracker.disarm(t);
            AITimeoutTracker.stopJournal();
        }
    }

    @Test
    public void threadsStartedOutsideTheJournalStayOutsideAfterTheCall() throws Exception {
        final java.util.List<Long> cuts = new java.util.ArrayList<>();
        AITimeoutTracker.journalCuts(cuts::add);
        final java.util.concurrent.CountDownLatch returned = new java.util.concurrent.CountDownLatch(1);
        final java.util.concurrent.atomic.AtomicBoolean cut = new java.util.concurrent.atomic.AtomicBoolean();
        final Thread straggler = AITimeoutTracker.outsideJournal(() -> {
            final Thread t = new Thread(() -> {
                final Object armed = AITimeoutTracker.arm(AITimeoutTracker.nanoTime() - 1, false);
                try {
                    returned.await();
                    AITimeoutTracker.check();
                } catch (AITimeoutTracker.Expired e) {
                    cut.set(true); // the clock alone cut it
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    AITimeoutTracker.disarm(armed);
                }
            });
            t.start();
            return t;
        });
        returned.countDown();
        straggler.join(10_000);
        final Object t = AITimeoutTracker.arm(AITimeoutTracker.nanoTime() - 1, false);
        try {
            Assert.assertTrue(cut.get(), "the straggler's check was cut by the clock");
            Assert.assertTrue(cuts.isEmpty(), "a thread started outside the journal records no cut after the call");
            Assert.assertThrows(AITimeoutTracker.Expired.class, AITimeoutTracker::check);
            Assert.assertEquals(cuts, java.util.List.of(1L), "the game's next check is still number 1");
        } finally {
            AITimeoutTracker.disarm(t);
            AITimeoutTracker.stopJournal();
        }
    }

    @Test
    public void workThatOutlivedItsWaitMarksTheReplay() {
        final java.util.List<Long> cuts = new java.util.ArrayList<>();
        AITimeoutTracker.journalCuts(cuts::add);
        try {
            final AITimeoutTracker.Wait wait = new AITimeoutTracker.Wait(); // numbers 1 and 2
            Assert.assertTrue(wait.start());
            wait.timedOut();
            wait.outlived(); // stopped where no check runs
            Assert.assertEquals(cuts, java.util.List.of(2L, -2L));

            AITimeoutTracker.replayCuts(c -> { }, new long[] {2, -2});
            final AITimeoutTracker.Wait replayed = new AITimeoutTracker.Wait();
            Assert.assertFalse(replayed.start(), "a replay does not run work it cannot repeat");
            Assert.assertTrue(AITimeoutTracker.replayReadUnjournaledClock(), "and is marked for the host to end");
        } finally {
            AITimeoutTracker.stopJournal();
        }
    }

    @Test
    public void aReplayedDecisionExpiresWhereItsScriptCutItNotWhereItsClockSays() {
        final java.util.List<Long> expired = new java.util.ArrayList<>();
        AITimeoutTracker.setExpiryListener((game, player, decision, elapsed, timeout) -> expired.add(elapsed));
        final long key = AITimeoutTracker.key(91, 1);
        final Object t = AITimeoutTracker.arm(AITimeoutTracker.nanoTime() + 15 * SEC, false);
        try {
            AITimeoutTracker.replayCuts(c -> { }, new long[] {2});
            // past its limit on this clock, but the script cut nothing: not expired
            AITimeoutTracker.begin(key, 0);
            AITimeoutTracker.check();
            AITimeoutTracker.end(key);
            Assert.assertTrue(expired.isEmpty(), "a replayed decision the script did not cut did not expire");
            // well inside its limit, but the script cuts it: expired
            AITimeoutTracker.begin(key, 15 * SEC);
            Assert.assertThrows(AITimeoutTracker.Expired.class, AITimeoutTracker::check);
            AITimeoutTracker.end(key);
            Assert.assertEquals(expired.size(), 1, "a replayed decision the script cut expired");
        } finally {
            AITimeoutTracker.stopJournal();
            AITimeoutTracker.setExpiryListener(null);
            AITimeoutTracker.disarm(t);
        }
    }
}
