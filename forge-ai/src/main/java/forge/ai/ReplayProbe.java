package forge.ai;

import forge.game.spellability.SpellAbility;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.function.Supplier;

/** Stops {@link ComputerUtil#targetPlayableSpellCard} from asking about a spell again while it is weighing that spell. */
final class ReplayProbe {
    private static final ThreadLocal<Set<SpellAbility>> ACTIVE =
            ThreadLocal.withInitial(() -> Collections.newSetFromMap(new IdentityHashMap<>()));

    private ReplayProbe() { }

    /**
     * As {@link ComputerUtil#protectRecursion}, but tracks the original ability on this thread instead of setting its
     * skip flag: recursive checks create fresh copies of the same original ability, and a flag left by an earlier cast
     * attempt must not hide the spell.
     */
    static <T> T protectRecursion(final SpellAbility original, final Supplier<T> evaluate, final T fallback) {
        final Set<SpellAbility> active = ACTIVE.get();
        if (!active.add(original)) {
            return fallback;
        }
        try {
            return RecursionGuards.inside(evaluate);
        } finally {
            active.remove(original);
            if (active.isEmpty()) {
                ACTIVE.remove();
            }
        }
    }
}
