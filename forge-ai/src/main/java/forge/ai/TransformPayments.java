package forge.ai;

import forge.game.card.Card;
import forge.game.combat.Combat;
import forge.game.spellability.SpellAbility;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Remembers, during one combat prediction, whether a creature's controller can pay to transform it.
 * <p>
 * A prediction asks this for every pair of creatures. For waterbend each answer takes a prediction of its own, because
 * likely blockers aren't tapped to pay. ReplacementHandler#rememberWhileStable can't hold these answers: planning a
 * payment taps cards and untaps them again, which forgets everything it remembers.
 */
final class TransformPayments {
    private static final ThreadLocal<TransformPayments> CURRENT = new ThreadLocal<>();

    private final Map<Question, Boolean> answers = new HashMap<>();
    private boolean asking = false;

    private TransformPayments() { }

    /** Runs a prediction that leaves the game as it is, apart from who attacks. A nested call shares the answers. */
    static <T> T remember(final Supplier<T> prediction) {
        if (CURRENT.get() != null) {
            return prediction.get();
        }
        CURRENT.set(new TransformPayments());
        try {
            return prediction.get();
        } finally {
            CURRENT.remove();
        }
    }

    static boolean canPay(final Card card, final SpellAbility transform) {
        return remember(() -> CURRENT.get().answer(card, transform));
    }

    private boolean answer(final Card card, final SpellAbility transform) {
        if (asking) {
            // who blocks while this payment is planned doesn't depend on yet another transform
            return false;
        }
        final Combat combat = card.getGame().getCombat();
        final Question question = new Question(System.identityHashCode(transform), card.getId(), transform.isSkip(),
                combat == null ? 0 : combat.getAttackers().size());
        Boolean known = answers.get(question);
        if (known == null) {
            asking = true;
            try {
                known = RecursionGuards.inside(() -> ComputerUtilCost.canPayCost(transform, card.getController(), false));
            } finally {
                asking = false;
            }
            answers.put(question, known);
        }
        return known;
    }

    /** Attackers may be tapped or needed, so each one declared asks again. */
    private record Question(int transform, int card, boolean skipped, int attackers) { }
}
