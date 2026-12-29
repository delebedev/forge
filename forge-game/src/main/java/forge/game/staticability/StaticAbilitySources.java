package forge.game.staticability;

import java.util.ArrayList;
import java.util.List;

import forge.game.Game;
import forge.game.card.Card;
import forge.game.zone.ZoneType;

/**
 * Finds the cards that have a static ability of one mode and can have it active. Combat asks for the same few modes for
 * every pair of creatures, and a search for legal targets or playable abilities for every card. So inside
 * {@link forge.game.replacement.ReplacementHandler#withStableCantHappenChecks} the board is searched once per mode. Only
 * the search is remembered here, not whether an ability applies: callers check its conditions, and may remember their own
 * answer, as {@link StaticAbilityCantAttackBlock#cantBlockBy} does.
 */
public final class StaticAbilitySources {
    private StaticAbilitySources() { }

    /** The cards with a static ability of this mode, in board order. The caller must not change the list. */
    public static List<Card> cardsWithMode(final Game game, final StaticAbilityMode mode) {
        return game.getReplacementHandler().rememberWhileStable(mode, () -> {
            final List<Card> result = new ArrayList<>();
            for (final Card ca : game.getCardsIn(ZoneType.STATIC_ABILITIES_SOURCE_ZONES)) {
                if (hasMode(ca, mode)) {
                    result.add(ca);
                }
            }
            return result;
        });
    }

    /** As cardsWithMode, with {@code card} last when it is not among the cards searched. */
    static List<Card> cardsWithModeAnd(final Card card, final StaticAbilityMode mode) {
        final Game game = card.getGame();
        final List<Card> board = cardsWithMode(game, mode);
        if (!hasMode(card, mode) || game.getCardsIn(ZoneType.STATIC_ABILITIES_SOURCE_ZONES).contains(card)) {
            return board;
        }
        final List<Card> result = new ArrayList<>(board);
        result.add(card);
        return result;
    }

    /** As cardsWithMode, with {@code card} first, in place of the card on the board it may be a copy of. */
    static List<Card> cardsWithModeAfter(final Card card, final StaticAbilityMode mode) {
        final List<Card> result = new ArrayList<>(cardsWithMode(card.getGame(), mode));
        result.remove(card);
        if (hasMode(card, mode)) {
            result.add(0, card);
        }
        return result;
    }

    private static boolean hasMode(final Card card, final StaticAbilityMode mode) {
        return card.getCurrentState().hasStaticAbilityMode(mode);
    }
}
