package forge.game;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import forge.game.card.Card;
import forge.game.zone.ZoneType;

/**
 * Finds the cards that {@link GameEntity#staticReplaceDamage} has a rule for by name. Combat predictions ask for them for
 * every pair of creatures, so inside {@link forge.game.replacement.ReplacementHandler#withStableCantHappenChecks} each
 * zone is searched once.
 */
public final class NamedDamageReplacers {
    /** Every name that the {@code staticReplaceDamage} of cards and players asks for. */
    private static final Set<String> NAMES = Set.of(
            "Sulfuric Vapors", "Pyromancer's Swath", "Furnace of Rath", "Dictate of the Twin Gods",
            "Gratuitous Violence", "Fire Servant", "Gisela, Blade of Goldnight", "Inquisitor's Flail",
            "Ghosts of the Innocent", "Benevolent Unicorn", "Divine Presence", "Lashknife Barrier", "Insult Effect",
            "Stronghold Furnace", "Mishra", "Pyromancer's Gauntlet", "Curse of Bloodletting", "Forethought Amulet",
            "Elderscale Wurm", "Obosh, the Preypiercer");

    private record Key(ZoneType zone) { }

    private NamedDamageReplacers() { }

    /** The caller must not change the list. */
    public static List<Card> in(final Game game, final ZoneType zone) {
        return game.getReplacementHandler().rememberWhileStable(new Key(zone), () -> {
            final List<Card> cards = new ArrayList<>();
            for (final Card c : game.getCardsIn(zone)) {
                if (NAMES.contains(c.getName())) {
                    cards.add(c);
                }
            }
            return cards;
        });
    }
}
