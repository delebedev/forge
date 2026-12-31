package forge.util;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Tracks the single shared deadline of an AI player's current "thinking" session, so that
 *  - every nested AI call (spell choice -> predicted combat -> attackers ...) stops at the SAME instant, and
 *  - the UI can draw a shrinking timer bar without touching AI internals.
 *
 * Writers: AI code (begin/end, always in try/finally).  Readers: UI (getRemainingFraction).
 * Nested begin() calls for the same key (see {@link #key}) are counted; the first one fixes the deadline.
 * A session that is still open well past its own timeout is considered leaked (a begin() without end())
 * and is replaced by the next begin(), so one bug can never leave a player with an expired deadline forever.
 * Allocation: one tiny Slot per (game, player), purged once idle slots pile up. Reads are lock free.
 */
public final class AITimeoutTracker {
    /** The bar becomes visible once this much time has elapsed. */
    public static final long SHOW_AFTER_NANOS = TimeUnit.SECONDS.toNanos(2);

    /** How long past its timeout a session may stay open before it is treated as leaked (package-private for tests). */
    static volatile long staleGraceNanos = TimeUnit.SECONDS.toNanos(2);

    /** The AI decision an outermost session belongs to, reported when its deadline passes. */
    public enum Decision {
        ATTACK, BLOCK, SPELL, OTHER;

        String label() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** Receives every session whose deadline passed before its outermost end(). */
    @FunctionalInterface
    public interface ExpiryListener {
        void expired(int gameId, int playerId, Decision decision, long elapsedNanos, long timeoutNanos);
    }

    private static final class Slot {
        volatile long startNanos;
        volatile long timeoutNanos;
        Decision decision = Decision.OTHER;
        volatile int depth;
        /** Set (under the slot's lock) once purged from SLOTS; a racing begin() must then fetch a fresh slot. */
        boolean removed;
    }

    /** Idle slots are purged once the map grows past this, so finished games do not leave slots behind forever. */
    private static final int PURGE_THRESHOLD = 64;

    /**
     * Key of one AI player's session. Player ids restart at 0 in every game while game ids are unique per JVM,
     * so two matches running side by side (or a sim and a real game) never share a deadline or a timer bar.
     */
    public static long key(final int gameId, final int playerId) {
        return ((long) gameId << 32) | (playerId & 0xFFFFFFFFL);
    }

    private static void purgeIdle() {
        for (final java.util.Map.Entry<Long, Slot> e : SLOTS.entrySet()) {
            final Slot s = e.getValue();
            synchronized (s) {
                if (s.depth == 0 && !s.removed) {
                    s.removed = true;
                    SLOTS.remove(e.getKey(), s);
                }
            }
        }
    }

    private static final ConcurrentHashMap<Long, Slot> SLOTS = new ConcurrentHashMap<>();
    private static volatile Runnable repaintHook;
    private static volatile ExpiryListener expiryListener;

    private AITimeoutTracker() { }

    /** UI registers this so a repaint is requested when the bar is due to appear (non-continuous rendering). */
    public static void setRepaintHook(final Runnable hook) {
        repaintHook = hook;
    }

    /** Registers the listener for expired sessions; null removes it. Every expiry is also logged. */
    public static void setExpiryListener(final ExpiryListener listener) {
        expiryListener = listener;
    }

    private static boolean isStale(final Slot s, final long now) {
        return s.depth > 0 && now - s.startNanos - s.timeoutNanos > staleGraceNanos;
    }

    public static void begin(final long key, final long timeoutNanos) {
        begin(key, timeoutNanos, Decision.OTHER);
    }

    /** Opens or nests a session; the outermost begin() fixes the deadline and the reported decision. */
    public static void begin(final long key, final long timeoutNanos, final Decision decision) {
        boolean outermost = false;
        long sessionStart = 0;
        Slot s;
        while (true) {
            Slot found = SLOTS.get(key);
            if (found == null) {
                if (SLOTS.size() > PURGE_THRESHOLD) {
                    purgeIdle();
                }
                found = new Slot();
                final Slot prev = SLOTS.putIfAbsent(key, found);
                if (prev != null) {
                    found = prev;
                }
            }
            s = found;
            synchronized (s) {
                if (s.removed) {
                    continue; // purged between lookup and lock: fetch (or create) a live slot
                }
                final long now = nanoTime();
                if (isStale(s, now)) {
                    s.depth = 0; // leaked session: start over
                }
                if (s.depth == 0) {
                    // publish start/timeout BEFORE depth so lock free readers never pair a live depth with old times
                    s.startNanos = now;
                    s.timeoutNanos = timeoutNanos;
                    s.decision = decision;
                    outermost = true;
                }
                sessionStart = s.startNanos;
                s.depth++;
            }
            break;
        }
        final Runnable hook = repaintHook;
        if (outermost && hook != null && timeoutNanos > SHOW_AFTER_NANOS) {
            final Slot slot = s;
            final long started = sessionStart;
            // wake the renderer exactly when the bar should show up, but only if this very session is still running then
            ThreadUtil.delay((int) TimeUnit.NANOSECONDS.toMillis(SHOW_AFTER_NANOS), () -> {
                if (slot.depth > 0 && slot.startNanos == started) {
                    hook.run();
                }
            });
        }
    }

    public static void end(final long key) {
        final Slot s = SLOTS.get(key);
        if (s == null) {
            return;
        }
        boolean barMayBeVisible = false;
        boolean expired = false;
        long elapsed = 0;
        long timeout = 0;
        Decision decision = Decision.OTHER;
        synchronized (s) {
            if (s.depth > 0 && --s.depth == 0) {
                elapsed = nanoTime() - s.startNanos;
                timeout = s.timeoutNanos;
                decision = s.decision;
                barMayBeVisible = elapsed >= SHOW_AFTER_NANOS;
                final CutJournal journal = journal();
                // a replay's decisions expire where its script cut them, not where its clock says
                expired = journal != null && journal.script != null ? journal.takeScriptedCut() : elapsed >= timeout;
            }
        }
        if (expired) {
            reportExpired(key, decision, elapsed, timeout);
        }
        final Runnable hook = repaintHook;
        if (barMayBeVisible && hook != null) {
            hook.run(); // one last repaint so the bar disappears immediately (not needed if it never showed)
        }
    }

    private static void reportExpired(final long key, final Decision decision, final long elapsedNanos, final long timeoutNanos) {
        final int gameId = (int) (key >>> 32);
        final int playerId = (int) key;
        // one key=value line per expired session, stable for log parsers
        IHasForgeLog.aiLog.warn("AI_TIMEOUT decision={} elapsed_ms={} timeout_ms={} game={} player={}",
                decision.label(), TimeUnit.NANOSECONDS.toMillis(elapsedNanos), TimeUnit.NANOSECONDS.toMillis(timeoutNanos),
                gameId, playerId);
        final ExpiryListener listener = expiryListener;
        if (listener != null) {
            // the report is diagnostic: a failing listener must not change the AI decision path
            try {
                listener.expired(gameId, playerId, decision, elapsedNanos, timeoutNanos);
            } catch (RuntimeException e) {
                IHasForgeLog.aiLog.warn("AI_TIMEOUT listener failed: {}", e.toString());
            }
        }
    }

    public static boolean isActive(final long key) {
        final Slot s = SLOTS.get(key);
        return s != null && s.depth > 0 && !isStale(s, nanoTime());
    }

    /** Absolute {@link #nanoTime()} deadline of the active session, or fallbackNanos from now when none is active. */
    public static long deadlineNanos(final long key, final long fallbackTimeoutNanos) {
        final long now = nanoTime();
        final Slot s = SLOTS.get(key);
        if (s != null && s.depth > 0 && !isStale(s, now)) {
            return s.startNanos + s.timeoutNanos;
        }
        return now + fallbackTimeoutNanos;
    }

    /**
     * 1.0 when the bar first appears (SHOW_AFTER elapsed) shrinking to 0.0 at the timeout.
     * Returns -1 when the bar must be hidden (no session, too early, finished or timed out).
     */
    public static float getRemainingFraction(final long key) {
        final Slot s = SLOTS.get(key);
        if (s == null || s.depth == 0) {
            return -1f;
        }
        final long start = s.startNanos;
        final long timeout = s.timeoutNanos;
        final long elapsed = nanoTime() - start;
        final long window = timeout - SHOW_AFTER_NANOS;
        if (window <= 0 || elapsed < SHOW_AFTER_NANOS || elapsed >= timeout) {
            return -1f;
        }
        return 1f - (float) (elapsed - SHOW_AFTER_NANOS) / (float) window;
    }

    // ---- hard deadline for the CURRENT thread (cooperative abort) ----

    /** Thrown by {@link #check()} when the thread's AI deadline has passed. Carries no stack trace (cheap). */
    public static final class Expired extends RuntimeException {
        private static final long serialVersionUID = 1L;

        Expired() {
            super("AI deadline reached");
        }

        @Override
        public synchronized Throwable fillInStackTrace() {
            return this;
        }
    }

    private static final class Limit {
        boolean armed;
        boolean honourInterrupt;
        long deadlineNanos;
    }

    private static final ThreadLocal<Limit> LIMIT = ThreadLocal.withInitial(Limit::new);

    /**
     * Arms this thread with an absolute {@link #nanoTime()} deadline; returns a token for {@link #disarm}.
     * Nested arming can only tighten the deadline, never extend it.
     * Always pair with disarm() in a finally block - also on pooled threads, or the next task inherits the limit.
     * @param honourInterrupt also abort when the thread is interrupted (for worker threads that get cancel(true))
     */
    public static Object arm(final long deadlineNanos, final boolean honourInterrupt) {
        final Limit l = LIMIT.get();
        final long[] prev = {l.armed ? 1 : 0, l.deadlineNanos, l.honourInterrupt ? 1 : 0};
        if (!l.armed || deadlineNanos - l.deadlineNanos < 0) {
            l.deadlineNanos = deadlineNanos;
        }
        l.armed = true;
        l.honourInterrupt |= honourInterrupt;
        return prev;
    }

    public static void disarm(final Object token) {
        final long[] prev = (long[]) token;
        final Limit l = LIMIT.get();
        l.armed = prev[0] == 1;
        l.deadlineNanos = prev[1];
        l.honourInterrupt = prev[2] == 1;
    }

    /** Cheap: call it inside AI loops. Throws {@link Expired} once the armed deadline passed (no-op when not armed). */
    public static void check() {
        final Limit l = LIMIT.get();
        if (!l.armed) {
            return;
        }
        final CutJournal journal = journal();
        if (journal == null) {
            if (nanoTime() - l.deadlineNanos >= 0 || (l.honourInterrupt && Thread.currentThread().isInterrupted())) {
                throw new Expired();
            }
            return;
        }
        final long ordinal = ++journal.checks;
        final long[] script = journal.script;
        if (script != null) {
            if (java.util.Arrays.binarySearch(script, ordinal) >= 0) {
                journal.scriptedCut = true;
                throw new Expired();
            }
        } else if (nanoTime() - l.deadlineNanos >= 0 || (l.honourInterrupt && Thread.currentThread().isInterrupted())) {
            journal.recorder.accept(ordinal);
            throw new Expired();
        }
    }

    /** Nanoseconds left of this thread's armed deadline (Long.MAX_VALUE when not armed or while a replay follows a script). */
    public static long remainingNanos() {
        final Limit l = LIMIT.get();
        return l.armed && !replayingCuts() ? l.deadlineNanos - nanoTime() : Long.MAX_VALUE;
    }

    // ---- the AI's clock: the one time source that can change an AI decision ----

    /** The AI's clock reads base plus the real time since origin times scale; real time until a test scales it. */
    private record Clock(long base, long origin, long scale) { }

    private static volatile Clock clock = new Clock(0, 0, 1);

    /**
     * The AI's clock, in nanoseconds: every time read that can change what the AI plays goes through here, except
     * in a search that calls {@link #markUnjournaledSearch()} (AiClockReadsTest keeps it so). Real time unless {@link #scaleClock} sped it up.
     */
    public static long nanoTime() {
        final Clock c = clock;
        return c.base + (System.nanoTime() - c.origin) * c.scale;
    }

    /**
     * Runs the AI's clock {@code factor} times as fast as real time from now on: every deadline and budget on it passes
     * that much sooner, as on a device {@code factor} times slower. 1 puts it back on real time. For tests and a host's
     * slow-device checks; a replay that follows a cut script must not notice it.
     */
    public static synchronized void scaleClock(final long factor) {
        if (factor < 1) {
            throw new IllegalArgumentException("clock scale must be at least 1");
        }
        clock = factor == 1 ? new Clock(0, 0, 1) : new Clock(nanoTime(), System.nanoTime(), factor);
    }

    /**
     * Starts an AI search the cut journal does not record: Flat Monte Carlo and the storm solver, which budget their
     * time on the system clock. A replay that reaches one may not decide as the recorded game did, so this marks the
     * replay ({@link #replayReadUnjournaledClock()}) for the host to end it instead of trusting where it got. The AI
     * goes on as live; throwing would only reach its fallbacks, which choose otherwise just as silently.
     */
    public static void markUnjournaledSearch() {
        final CutJournal journal = journal();
        if (journal != null && journal.script != null) {
            journal.unjournaledRead = true;
        }
    }

    /**
     * Whether the current replay may not be the recorded game, so the host must end it: it ran a
     * search that calls {@link #markUnjournaledSearch()}, a replayed {@link Wait} gave up at its hang bound ({@link Wait#timedOut()}), or it
     * reached work the recording marked as outliving its wait ({@link Wait#start()}). The mark outlasts
     * {@link #liveCuts()} for the host to read.
     */
    public static boolean replayReadUnjournaledClock() {
        final CutJournal journal = journal();
        return journal != null && journal.unjournaledRead;
    }

    // ---- journaled cut-offs: a replayed game stops the AI where the recorded one did, whatever the clock says ----

    private static final class CutJournal {
        final java.util.function.LongConsumer recorder;
        long checks;
        volatile long[] script;
        volatile boolean unjournaledRead;
        /** The script cut something since the last session ended. */
        volatile boolean scriptedCut;

        boolean takeScriptedCut() {
            final boolean cut = scriptedCut;
            scriptedCut = false;
            return cut;
        }

        CutJournal(final java.util.function.LongConsumer recorder, final long[] script) {
            this.recorder = recorder;
            this.script = script;
        }
    }

    private static volatile CutJournal cutJournal;

    /** Set by {@link #outsideJournal} for its work and every thread the work starts. */
    private static final InheritableThreadLocal<Boolean> OUTSIDE_JOURNAL = new InheritableThreadLocal<>();

    /** The game's journal, or null for AI work outside it ({@link #outsideJournal}). */
    private static CutJournal journal() {
        return Boolean.TRUE.equals(OUTSIDE_JOURNAL.get()) ? null : cutJournal;
    }

    /**
     * Numbers every armed {@link #check()} from 1 and tells {@code recorder} the number of each check the clock cuts
     * off. Given the same game, seed and inputs, the AI reaches the same checks in the same order, so these numbers
     * are all a replay needs to cut where this game did. The recorder also gets the numbers of {@link Wait}s that gave
     * up, and {@code -(n)} for work that outlived its wait; a host stores every number and passes them back to
     * {@link #replayCuts} unchanged. The numbers only reproduce when the AI's checks run on one thread at a time, as in
     * a single-threaded runtime.
     */
    public static void journalCuts(final java.util.function.LongConsumer recorder) {
        cutJournal = new CutJournal(recorder, null);
    }

    /**
     * Numbers checks as {@link #journalCuts} does, but cuts exactly the checks in {@code ordinals} and never reads the
     * clock, until {@link #liveCuts()}. A replay of a recorded game then decides as the recorded game did, on a
     * faster or slower machine alike.
     */
    public static void replayCuts(final java.util.function.LongConsumer recorder, final long[] ordinals) {
        final long[] script = ordinals.clone();
        java.util.Arrays.sort(script);
        cutJournal = new CutJournal(recorder, script);
    }

    /**
     * Repeats a recorded game from here on: as {@link #replayCuts}, but the numbering goes on. For a host that restored
     * a running game from a copy, so its checks before the copy never run again; their numbers in {@code ordinals} have
     * no effect.
     */
    public static void replayCutsFromHere(final long[] ordinals) {
        final CutJournal journal = cutJournal;
        if (journal == null) {
            throw new IllegalStateException("no cut journal to go on from");
        }
        final long[] script = ordinals.clone();
        java.util.Arrays.sort(script);
        journal.unjournaledRead = false;
        journal.scriptedCut = false;
        journal.script = script;
    }

    /** Ends a replay: the clock cuts again, numbering goes on, and its cuts go to the recorder. */
    public static void liveCuts() {
        final CutJournal journal = cutJournal;
        if (journal != null) {
            journal.script = null;
        }
    }

    /**
     * Runs AI work the game does not play, such as advice for a player, outside the cut journal: its checks are not
     * numbered and the clock alone cuts them, so the game's numbers and cuts stay as they would be without it. Threads
     * the work starts (an eval thread, a pool task) stay outside too, also when they outlive the call. Call it while the
     * game's own AI is not running.
     */
    public static <T> T outsideJournal(final java.util.function.Supplier<T> work) {
        final Boolean outer = OUTSIDE_JOURNAL.get();
        OUTSIDE_JOURNAL.set(Boolean.TRUE);
        try {
            return work.get();
        } finally {
            OUTSIDE_JOURNAL.set(outer);
        }
    }

    /** Stops numbering checks; the clock alone cuts again. */
    public static void stopJournal() {
        cutJournal = null;
    }

    /**
     * A timed wait for AI work on another thread (an eval thread, a pool task), numbered the way {@link #check()}
     * numbers checks, so a replay gives up where the recorded game's wait did. Make it on the waiting thread before
     * the work is handed over. It takes two numbers, n and n + 1: the wait gave up before the work started, or after.
     * A third record, {@code -(n + 1)}, says the work outlived its wait ({@link #outlived()}).
     */
    public static final class Wait {
        private static final int NEW = 0;
        private static final int STARTED = 1;
        private static final int ABANDONED = 2;
        /**
         * How long a replay waits for work the recorded wait gave up on after it started: that work stops at its own
         * scripted cut, so only work stuck where no check runs ever reaches this, and then the replay is marked.
         */
        private static final long REPLAY_HANG_NANOS = TimeUnit.SECONDS.toNanos(60);

        private final long ordinal;
        private final java.util.concurrent.atomic.AtomicInteger state = new java.util.concurrent.atomic.AtomicInteger(NEW);

        public Wait() {
            final CutJournal journal = journal();
            if (journal == null) {
                ordinal = 0;
            } else {
                ordinal = journal.checks + 1;
                journal.checks += 2;
            }
        }

        /**
         * Call first in the work: false when the wait already gave up, or when a replay must skip work the recorded
         * game gave up before it started (or whose recorded work outlived its wait, so the replay cannot repeat it).
         */
        public boolean start() {
            if (!state.compareAndSet(NEW, STARTED)) {
                return false;
            }
            if (scripted(-(ordinal + 1))) {
                markUnrepeatable();
                return false;
            }
            return !scripted(ordinal);
        }

        /** How long to wait for the work: {@code liveNanos} live; in a replay until it is done, within a hang bound. */
        public long nanos(final long liveNanos) {
            if (!replayingCuts()) {
                return liveNanos;
            }
            return scripted(ordinal + 1) ? REPLAY_HANG_NANOS : Long.MAX_VALUE;
        }

        /**
         * The wait gave up: live, a journal records it as a cut, numbered by whether the work had started; in a
         * replay, only the hang bound gives up, so the replay is marked.
         */
        public void timedOut() {
            final boolean before = state.compareAndSet(NEW, ABANDONED);
            final CutJournal journal = journal();
            if (ordinal <= 0 || journal == null) {
                return;
            }
            if (journal.script != null) {
                journal.unjournaledRead = true;
            } else {
                journal.recorder.accept(before ? ordinal : ordinal + 1);
            }
        }

        /**
         * The work outlived its wait and may be stopped where no check runs: a journal records that a replay cannot
         * repeat it, and a replay reaching it is marked ({@link #replayReadUnjournaledClock()}).
         */
        public void outlived() {
            final CutJournal journal = journal();
            if (ordinal > 0 && journal != null && journal.script == null) {
                journal.recorder.accept(-(ordinal + 1));
            }
        }

        /**
         * Whether a replay drops the work's result because the recorded wait gave up. The replay waited for the work
         * instead ({@link #nanos}), and the work stopped at its own recorded cut.
         */
        public boolean replayGivesUp() {
            final boolean givesUp = scripted(ordinal) || scripted(ordinal + 1);
            if (givesUp) {
                journal().scriptedCut = true;
            }
            return givesUp;
        }

        private static boolean scripted(final long ordinal) {
            final CutJournal journal = journal();
            final long[] script = journal == null ? null : journal.script;
            return ordinal != 0 && script != null && java.util.Arrays.binarySearch(script, ordinal) >= 0;
        }

        private static void markUnrepeatable() {
            final CutJournal journal = journal();
            if (journal != null) {
                journal.unjournaledRead = true;
            }
        }
    }

    /** Whether checks follow a replay's script instead of the clock; waits must not time out then. */
    public static boolean replayingCuts() {
        final CutJournal journal = journal();
        return journal != null && journal.script != null;
    }

    /**
     * Nanoseconds left for a caller that may or may not be armed: the tighter of this thread's armed deadline
     * and the player's session deadline (or a fresh fallback timeout when there is no session).
     * Use this instead of {@link #remainingNanos()} for waits - outside a replay an unarmed caller must not wait
     * "forever". While a replay follows a cut script ({@link #replayingCuts()}) it is Long.MAX_VALUE: the script, not
     * the clock, cuts the AI, so waits do not time out.
     */
    public static long remainingNanos(final long key, final long fallbackTimeoutNanos) {
        if (replayingCuts()) {
            return Long.MAX_VALUE;
        }
        return Math.min(remainingNanos(), deadlineNanos(key, fallbackTimeoutNanos) - nanoTime());
    }
}