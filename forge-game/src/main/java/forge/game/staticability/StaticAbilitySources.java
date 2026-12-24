package forge.game.staticability;

import java.util.ArrayList;
import java.util.List;

import forge.game.Game;
import forge.game.card.Card;
import forge.game.zone.ZoneType;

/**
 * Finds the static abilities of one mode among the cards that can have an active one. Combat asks for the same few modes
 * for every pair of creatures, so inside {@link forge.game.replacement.ReplacementHandler#withStableCantHappenChecks} the
 * board is searched once per mode. Whether an ability applies is never remembered: callers check its conditions.
 */
public final class StaticAbilitySources {
    private final List<Card> cards = new ArrayList<>();
    private final List<StaticAbility> abilities = new ArrayList<>();

    private StaticAbilitySources() { }

    /** The abilities with this mode, in board order. */
    public static List<StaticAbility> withMode(final Game game, final StaticAbilityMode mode) {
        return find(game, mode).abilities;
    }

    /** As withMode, but {@code first} are asked before the board and replace it: they may be copies of cards on it. */
    public static List<StaticAbility> withModeFirst(final StaticAbilityMode mode, final Card... first) {
        final StaticAbilitySources board = find(first[0].getGame(), mode);
        final StaticAbilitySources result = new StaticAbilitySources();
        for (int i = 0; i < first.length; i++) {
            if (first[i] != null && !contains(first, i, first[i])) {
                result.add(first[i], mode);
            }
        }
        if (result.abilities.isEmpty() && board.abilities.isEmpty()) {
            return result.abilities;
        }
        for (int i = 0; i < board.cards.size(); i++) {
            if (!contains(first, first.length, board.cards.get(i))) {
                result.abilities.add(board.abilities.get(i));
            }
        }
        return result.abilities;
    }

    /** As withMode, with the abilities of {@code card} added when it is not among the cards searched. */
    public static List<StaticAbility> withModeAnd(final StaticAbilityMode mode, final Card card) {
        final Game game = card.getGame();
        final List<StaticAbility> board = find(game, mode).abilities;
        final StaticAbilitySources own = new StaticAbilitySources();
        own.add(card, mode);
        if (own.abilities.isEmpty() || game.getCardsIn(ZoneType.STATIC_ABILITIES_SOURCE_ZONES).contains(card)) {
            return board;
        }
        final List<StaticAbility> result = new ArrayList<>(board);
        result.addAll(own.abilities);
        return result;
    }

    private static StaticAbilitySources find(final Game game, final StaticAbilityMode mode) {
        return game.getReplacementHandler().rememberWhileStable(mode, () -> {
            final StaticAbilitySources result = new StaticAbilitySources();
            for (final Card ca : game.getCardsIn(ZoneType.STATIC_ABILITIES_SOURCE_ZONES)) {
                result.add(ca, mode);
            }
            return result;
        });
    }

    private void add(final Card card, final StaticAbilityMode mode) {
        for (final StaticAbility stAb : card.getStaticAbilities()) {
            if (stAb.checkMode(mode)) {
                cards.add(card);
                abilities.add(stAb);
            }
        }
    }

    private static boolean contains(final Card[] cards, final int count, final Card card) {
        for (int i = 0; i < count; i++) {
            if (card.equals(cards[i])) {
                return true;
            }
        }
        return false;
    }
}
