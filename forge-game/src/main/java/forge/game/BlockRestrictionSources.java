package forge.game;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;

import forge.game.card.Card;
import forge.game.staticability.StaticAbility;
import forge.game.staticability.StaticAbilityMode;
import forge.game.zone.ZoneType;

/**
 * The cards whose block restrictions a creature's ability text may list. Looking for them in the whole game for each
 * creature of a large batch of view updates makes the batch quadratic in the board size, and a resolution that makes
 * many tokens cubic, so a batch looks once.
 */
public final class BlockRestrictionSources {
    private final Game game;
    // set while a batch of card views is rebuilt
    private List<Card> batch;
    private int scans;

    BlockRestrictionSources(final Game game) {
        this.game = game;
    }

    /** The cards with a CantBlockBy or MinMaxBlocker static ability, active or not, in game order. */
    public List<Card> get() {
        return batch != null ? batch : find();
    }

    /** Updates each card, which must not change the game, looking for the sources once for all of them. */
    void updateEach(final Collection<Card> cards, final Consumer<Card> update) {
        final List<Card> outer = batch;
        batch = cards.size() > 1 ? find() : null;
        try {
            cards.forEach(update);
        } finally {
            batch = outer;
        }
    }

    private List<Card> find() {
        scans++;
        final List<Card> result = new ArrayList<>();
        for (final Card c : game.getCardsIn(ZoneType.STATIC_ABILITIES_SOURCE_ZONES)) {
            for (final StaticAbility stAb : c.getStaticAbilities()) {
                if (stAb.checkMode(StaticAbilityMode.CantBlockBy) || stAb.checkMode(StaticAbilityMode.MinMaxBlocker)) {
                    result.add(c);
                    break;
                }
            }
        }
        return result;
    }

    /** How many times the game was searched; for tests. */
    int getScans() {
        return scans;
    }
}
