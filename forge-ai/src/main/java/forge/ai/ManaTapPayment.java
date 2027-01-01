package forge.ai;

import forge.game.card.Card;
import forge.game.card.CardCollection;
import forge.game.cost.Cost;
import forge.game.cost.CostTap;
import forge.game.cost.CostTapType;
import forge.game.mana.ManaCostBeingPaid;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;

import java.util.Collection;
import java.util.List;
import java.util.Set;

/** The taps of a test payment, which never taps a real card. */
final class ManaTapPayment {
    private CardCollection committed;
    private CardCollection pending;

    static ManaTapPayment forSources(final Iterable<SpellAbility> sources) {
        for (final SpellAbility mana : sources) {
            if (mana.getPayCosts().hasSpecificCostType(CostTapType.class)) {
                return new ManaTapPayment();
            }
        }
        return null;
    }

    boolean choose(final Player payer, final SpellAbility mana, final SpellAbility paying,
            final ManaCostBeingPaid cost, final List<SpellAbility> paid,
            final Collection<Card> reserved, final Collection<Card> sacrificed) {
        pending = null;
        final Cost price = mana.getPayCosts();
        final Card source = mana.getHostCard();
        if (price.hasTapCost() && committed != null && committed.contains(source)) {
            return false;
        }
        if (!price.hasSpecificCostType(CostTapType.class)) {
            return true;
        }

        final CardCollection unavailable = new CardCollection(reserved);
        unavailable.addAll(sacrificed);
        unavailable.addAll(cost.getTappedToReduce());
        unavailable.addAll(paying.getTappedForConvoke());
        if (paying.getPayCosts().hasTapCost()) {
            unavailable.add(paying.getHostCard());
        }
        if (committed != null) {
            unavailable.addAll(committed);
        }
        for (final SpellAbility used : paid) {
            if (used.getPayCosts().hasTapCost()) {
                unavailable.add(used.getHostCard());
            }
        }
        // Use the mana activation's context for its cost, not the spell it funds.
        final int reservedBeforeChoice = unavailable.size();
        if (!ComputerUtilCost.checkTapTypeCost(payer, price, source, mana, unavailable)) {
            return false;
        }
        pending = unavailable.subList(reservedBeforeChoice, unavailable.size());
        return true;
    }

    void commit(final Player payer, final Collection<SpellAbility> remaining) {
        if (pending == null || pending.isEmpty()) {
            return;
        }
        if (committed == null) {
            committed = new CardCollection();
        }
        committed.addAll(pending);
        remaining.removeIf(mana -> mana.getPayCosts().hasTapCost() && pending.contains(mana.getHostCard()));
        // The AI checks the spell's additional tap cost against the cards its mana payment already used.
        final Set<Card> remembered = AiCardMemory.getMemorySet(payer, AiCardMemory.MemorySet.PAYS_TAP_COST);
        if (remembered != null) {
            remembered.addAll(pending);
        }
    }

    /** Only a nonzero fixed tap cost, without another cost or activation limit, is safe to repeat here. */
    static boolean canRepeat(final SpellAbility mana) {
        final Cost cost = mana.getPayCosts();
        final CostTapType tap = cost.getCostPartByType(CostTapType.class);
        if (tap == null || cost.getCostParts().size() != 1 || mana.isExhaust() || mana.isPowerUp() || mana.isBoast()
                || mana.getRestrictions().getLimitToCheck() != null || mana.getRestrictions().getGameLimitToCheck() != null) {
            return false;
        }
        final Integer count = tap.convertAmount();
        return count != null && count > 0;
    }

    static boolean retireAfterUse(final SpellAbility used, final SpellAbility candidate) {
        if (!used.getHostCard().equals(candidate.getHostCard())) {
            return false;
        }
        // A real {T} doesn't stop that permanent's other ability from tapping other permanents.
        return used == candidate || !used.getPayCosts().hasOnlySpecificCostType(CostTap.class) || !canRepeat(candidate);
    }
}
