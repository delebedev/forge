package forge.ai;

import java.util.function.Supplier;

/**
 * Tells apart answers given inside a recursion guard from those given outside it. A guard cuts a question short when it
 * is asked again while it is being answered, so what is asked inside can get another answer than the same question
 * outside, although the game is the same. Whoever remembers such answers keeps {@link #current} in the key.
 */
final class RecursionGuards {
    private static final Object NONE = new Object();
    private static final ThreadLocal<Object> CURRENT = ThreadLocal.withInitial(() -> NONE);

    private RecursionGuards() { }

    /** The innermost guard this thread is inside; every time a guard is entered it is another one. */
    static Object current() {
        return CURRENT.get();
    }

    static <T> T inside(final Supplier<T> guarded) {
        final Object outer = CURRENT.get();
        CURRENT.set(new Object());
        try {
            return guarded.get();
        } finally {
            CURRENT.set(outer);
        }
    }
}
