package forge.game;

import com.google.common.collect.Multiset;

import forge.game.card.CounterType;

/**
 * The most counters of one kind a permanent, card or player holds. The rules set no limit; this one keeps
 * doubling effects from overflowing the int that counts them. Counters past it are not put there.
 */
public final class CounterLimit {
    public static final int MAX = 9999;

    private CounterLimit() {
    }

    public static int cap(final int amount) {
        return Math.min(amount, MAX);
    }

    /** How many more counters fit on top of {@code current}. */
    public static int room(final int current) {
        return Math.max(0, MAX - current);
    }

    public static void cap(final Multiset<CounterType> counters) {
        for (final CounterType type : counters.elementSet()) {
            if (counters.count(type) > MAX) {
                counters.setCount(type, MAX);
            }
        }
    }
}
