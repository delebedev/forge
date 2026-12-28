package forge.ai;

import forge.StaticData;
import forge.card.CardDb;
import forge.card.CardRules;
import forge.card.CardSplitType;
import forge.card.ICardFace;
import forge.game.card.Card;
import forge.game.player.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

final class CardNameChoices {
    private CardNameChoices() {
    }

    static Map<Card, String> allowedNames(final Iterable<Card> candidates, final Player ai,
            final Predicate<ICardFace> limit, final Set<String> taken) {
        final Map<Card, String> names = new HashMap<>();
        final CardDb cards = StaticData.instance().getCommonCards();
        for (final Card card : candidates) {
            // The old pool already considered hidden nonlands. Newly eligible lands must be visible.
            if (card.isLand() && (!card.getView().canBeShownTo(ai.getView())
                    || !card.getView().canFaceDownBeShownTo(ai.getView()))) {
                continue;
            }
            final String name = allowedName(cards, card, limit, taken);
            if (name != null) {
                names.put(card, name);
            }
        }
        return names;
    }

    private static String allowedName(final CardDb cards, final Card card, final Predicate<ICardFace> limit,
            final Set<String> taken) {
        final String name = card.getName();
        // The limit applies to the printed name, not to a card's current types.
        final ICardFace face = cards.getFaceByName(name);
        if (face != null) {
            return limit.test(face) ? name : null;
        }
        // A split card can have a combined game name, but only its individual face names are legal.
        final CardRules rules = cards.getRules(name, false);
        if (rules == null || rules.getSplitType() != CardSplitType.Split) {
            return null;
        }
        final ICardFace left = rules.getMainPart();
        final ICardFace right = rules.getOtherPart();
        final boolean canNameLeft = card.sharesNameWith(left.getName()) && limit.test(left);
        final boolean canNameRight = card.sharesNameWith(right.getName()) && limit.test(right);
        if (canNameRight && (!canNameLeft || (taken.contains(left.getName()) && !taken.contains(right.getName())))) {
            return right.getName();
        }
        return canNameLeft ? left.getName() : null;
    }
}
