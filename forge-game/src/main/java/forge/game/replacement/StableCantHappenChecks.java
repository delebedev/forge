package forge.game.replacement;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

import org.apache.commons.lang3.tuple.Pair;

import forge.game.Game;
import forge.game.ability.AbilityKey;
import forge.game.zone.Zone;
import forge.util.collect.FCollectionView;

/**
 * Remembers what the game was searched for while a caller asks the same questions many times and the game does not
 * change, such as a batch of payability probes or a combat prediction. Inside {@link #run} that is:
 * <ul>
 * <li>the list of replacement effects that getReplacementList would try, for any event except Moved;
 * <li>whether a card can become tapped or untapped;
 * <li>what callers keep with {@link #remember}, such as the cards with a static ability of one mode.
 * </ul>
 * Apart from the tap and untap answers, whether an effect applies is asked every time. Any game event, static ability
 * check, replacement run or change of who attacks or blocks forgets what was remembered, so a probe that changes the
 * game and restores it gets fresh answers. Nothing is remembered while static abilities are checked, because that changes
 * the game step by step (see {@link #pause}).
 */
final class StableCantHappenChecks {
    private final Game game;
    private final ReplacementHandler handler;
    // The thread inside run, if any; only it reads or writes the verdicts.
    private volatile Thread owner = null;
    private boolean paused = false; // only the owner reads or writes it
    // Bumped by forget(), from any thread.
    private volatile int gameChanges = 0;
    // Tap and Untap verdicts, and remember() answers, found while gameChanges was verdictsChanges.
    private final Map<Key, Boolean> verdicts = new HashMap<>();
    private final Map<Object, Object> remembered = new HashMap<>();
    private int verdictsChanges = -1;
    // Every effect getReplacementList would try, in its order, with its card's zone.
    private List<Pair<ReplacementEffect, Zone>> effects = null;

    StableCantHappenChecks(final Game game, final ReplacementHandler handler) {
        this.game = game;
        this.handler = handler;
    }

    /**
     * Runs {@code body} with answers remembered on this thread. Each outermost call starts with nothing remembered. A
     * nested call, or a call while another thread is inside, runs {@code body} as it is.
     */
    <T> T run(final Supplier<T> body) {
        if (owner != null) {
            return body.get();
        }
        // start from nothing: the game may have changed since the last scope without a game event
        forget();
        owner = Thread.currentThread();
        try {
            return body.get();
        } finally {
            owner = null;
        }
    }

    /** Runs {@code body}, which changes the game step by step, without keeping answers found on the way. */
    void pause(final Runnable body) {
        final boolean pauses = remembers();
        forget();
        if (pauses) {
            paused = true;
        }
        try {
            body.run();
        } finally {
            if (pauses) {
                paused = false;
            }
            forget();
        }
    }

    private boolean remembers() {
        return owner == Thread.currentThread() && !paused;
    }

    void forget() {
        gameChanges++;
    }

    /** Whether {@link #cantHappen} answers this check now. */
    boolean covers(final ReplacementType event, final Map<AbilityKey, Object> runParams) {
        // Card.canTap passes Affected and IsCombat, Card.canUntap Affected and Player
        return remembers() && runParams.size() <= 2
                && (event == ReplacementType.Tap || event == ReplacementType.Untap);
    }

    boolean cantHappen(final ReplacementType event, final Map<AbilityKey, Object> runParams) {
        final int changes = forgetIfChanged();
        final Key key = new Key(event, runParams.get(AbilityKey.Affected),
                runParams.get(AbilityKey.IsCombat), runParams.get(AbilityKey.Player));
        Boolean known = verdicts.get(key);
        if (known == null) {
            final List<ReplacementEffect> found = new ArrayList<>(1);
            collect(event, runParams, ReplacementLayer.CantHappen, found);
            known = !found.isEmpty();
            if (gameChanges == changes) {
                verdicts.put(key, known);
            }
        }
        return known;
    }

    /**
     * Inside {@link #run}, on its thread, does what getReplacementList does for this event without searching every card
     * for effects again. Only the search is shared: whether each effect applies is asked every time.
     * @return false when the caller must search itself
     */
    boolean collect(final ReplacementType event, final Map<AbilityKey, Object> runParams, final ReplacementLayer layer,
            final List<ReplacementEffect> found) {
        // a Moved event may look at copies of the cards instead
        if (!remembers() || event == ReplacementType.Moved) {
            return false;
        }
        forgetIfChanged();
        if (effects == null) {
            effects = findEffects();
        }
        // asking an effect may start another search, so keep reading the same list
        for (final Pair<ReplacementEffect, Zone> effect : effects) {
            if (!ReplacementHandler.skipsManaEventZone(event, effect.getRight())
                    && !handler.collectReplacer(effect.getLeft(), event, runParams, layer, effect.getRight(), found)) {
                break;
            }
        }
        return true;
    }

    /**
     * Inside {@link #run}, on its thread and not in {@link #pause}, returns the answer remembered under {@code key} since the game last changed,
     * computing it on first use; elsewhere computes it every time. For answers that depend only on the game, which the
     * caller must not modify.
     */
    @SuppressWarnings("unchecked")
    <T> T remember(final Object key, final Supplier<T> compute) {
        if (!remembers()) {
            return compute.get();
        }
        final int changes = forgetIfChanged();
        T known = (T) remembered.get(key);
        if (known == null) {
            known = compute.get();
            if (known != null && gameChanges == changes) {
                remembered.put(key, known);
            }
        }
        return known;
    }

    /** Forgets what was remembered if the game changed since; returns the gameChanges it is now valid for. */
    private int forgetIfChanged() {
        final int changes = gameChanges;
        if (verdictsChanges != changes) {
            verdicts.clear();
            remembered.clear();
            effects = null;
            verdictsChanges = changes;
        }
        return changes;
    }

    /** The effects of the cards getReplacementList visits, in its order. */
    private List<Pair<ReplacementEffect, Zone>> findEffects() {
        final List<Pair<ReplacementEffect, Zone>> result = new ArrayList<>();
        game.forEachCardInGame(c -> {
            final FCollectionView<ReplacementEffect> cardEffects = c.getReplacementEffects();
            if (cardEffects.isEmpty()) {
                return true;
            }
            final Zone cardZone = game.getZoneOf(c);
            for (final ReplacementEffect re : cardEffects) {
                result.add(Pair.of(re, cardZone));
            }
            return true;
        }, false);
        return result;
    }

    /** The affected object by identity: an LKI copy shares its card's id, and so its equals. */
    private record Key(ReplacementType event, Object affected, Object isCombat, Object player) {
        @Override
        public boolean equals(final Object o) {
            return o instanceof Key k && event == k.event && affected == k.affected
                    && Objects.equals(isCombat, k.isCombat) && Objects.equals(player, k.player);
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(affected) * 31 + event.hashCode();
        }
    }
}
