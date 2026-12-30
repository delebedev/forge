package forge.ai;

import forge.card.mana.ManaAtom;
import forge.card.mana.ManaCost;
import forge.card.mana.ManaCostShard;
import forge.game.Game;
import forge.game.TriggerReplacementBase;
import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.card.CardLists;
import forge.game.card.CardPredicates;
import forge.game.cost.Cost;
import forge.game.cost.CostAdjustment;
import forge.game.cost.CostPart;
import forge.game.cost.CostPartMana;
import forge.game.cost.CostRemoveCounter;
import forge.game.cost.CostSacrifice;
import forge.game.cost.CostTap;
import forge.game.cost.CostTapType;
import forge.game.keyword.Keyword;
import forge.game.mana.Mana;
import forge.game.player.Player;
import forge.game.replacement.ReplacementType;
import forge.game.spellability.AbilityManaPart;
import forge.game.spellability.SpellAbility;
import forge.game.staticability.StaticAbilityMode;
import forge.game.trigger.Trigger;
import forge.game.trigger.TriggerType;
import forge.game.zone.Zone;
import forge.game.zone.ZoneType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A read-only quote at the X announcement, after casting or activation costs are chosen.
 * A null component means the corresponding answer is unknown. This is not an automatic payment plan.
 */
public record ManaXQuote(Integer maximum, Integer genericReduction) {
    private static final Set<String> SIMPLE_MANA_PARAMS = Set.of(
            "AB", "Cost", "Produced", "Amount", "SpellDescription", "StackDescription", "Secondary");
    private static final ManaXQuote UNKNOWN = new ManaXQuote(null, null);

    public static ManaXQuote forCast(final SpellAbility cast, final Player payer) {
        final CostAdjustment.ManaXPrice price = CostAdjustment.quoteManaX(cast, payer);
        if (price == null) {
            return UNKNOWN;
        }
        return new ManaXQuote(price.onlyMana() ? maximum(cast, payer, price, false) : null, price.genericReductionOfX());
    }

    public static ManaXQuote forActivation(final SpellAbility ability, final Player payer) {
        final CostAdjustment.ManaXPrice price = CostAdjustment.quoteActivationManaX(ability, payer);
        if (price == null) {
            return UNKNOWN;
        }
        return new ManaXQuote(maximum(ability, payer, price, true),
                price.discountFloor() == 0 ? price.genericReductionOfX() : null);
    }

    private static Integer maximum(final SpellAbility ability, final Player payer,
            final CostAdjustment.ManaXPrice price, final boolean activation) {
        if (usesOtherPayment(ability) || payer.hasKeyword("PayLifeInsteadOf:B") || payer.hasKeyword("Piracy")) {
            return null;
        }
        final ManaCost mana = price.mana();
        final List<Byte> required = new ArrayList<>();
        for (final ManaCostShard shard : mana) {
            if (shard == ManaCostShard.X) {
                continue;
            }
            if (shard.isPhyrexian() || shard.isOr2Generic() || shard.isSnow()) {
                return null;
            }
            required.add((byte) (shard.getShard() & ManaAtom.ALL_MANA_TYPES));
        }
        final Card reserved = activation && price.costs().hasTapCost() ? ability.getHostCard() : null;
        final ManaSupply supply = manaSupply(payer, reserved, activation);
        if (supply == null || !ManaSourceAllocation.canPayColoredPips(required, supply.colors)) {
            return null;
        }
        if (activation) {
            return activationMaximum(ability, payer, price, supply, required.size());
        }
        final long generic = supply.total - required.size() - mana.getGenericCost() + price.genericDiscount();
        return generic < 0 ? null : (int) Math.min(Integer.MAX_VALUE, generic / mana.countX());
    }

    private static Integer activationMaximum(final SpellAbility ability, final Player payer,
            final CostAdjustment.ManaXPrice price, final ManaSupply supply, final int colors) {
        CostTapType tap = null;
        boolean sacrifices = false;
        for (final CostPart part : price.costs().getCostParts()) {
            // A source counter cost is paid after mana. Complex mana abilities that remove
            // those counters do not qualify as simple sources in the first place.
            if (part instanceof CostPartMana || part instanceof CostTap
                    || (part instanceof CostRemoveCounter && part.payCostFromSource())) {
                continue;
            }
            if (part instanceof CostTapType type && tap == null && simplePermanentType(part)
                    && ("X".equals(part.getAmount()) || part.convertAmount() != null)) {
                tap = type;
                continue;
            }
            if (part instanceof CostSacrifice && !sacrifices && (part.payCostFromSource() || simplePermanentType(part))
                    && ("X".equals(part.getAmount()) || part.convertAmount() != null)) {
                sacrifices = true;
                // A permanent may legally tap for mana before it is sacrificed. Leave the
                // quote open for that interaction; simple tap costs cannot reuse a tap.
                if (part.payCostFromSource() ? supply.sources.containsKey(ability.getHostCard())
                        : CardLists.getValidCards(payer.getCardsIn(ZoneType.Battlefield), part.getType().split(";"),
                                payer, ability.getHostCard(), ability).stream().anyMatch(card ->
                                        supply.sources.containsKey(card) && CardPredicates.canBeSacrificedBy(ability, false).test(card))) {
                    return null;
                }
                continue;
            }
            return null;
        }
        final List<Integer> lostMana = new ArrayList<>();
        if (tap != null) {
            if (sacrifices) {
                return null;
            }
            for (final Card card : tap.getTapCandidates(ability, payer)) {
                lostMana.add(supply.sources.getOrDefault(card, 0));
            }
            if (colors > 0 && lostMana.stream().anyMatch(n -> n > 0)) {
                return null; // Reserving a source also changes which colors can be paid.
            }
        }
        lostMana.sort(null);
        final long[] reservedMana = new long[lostMana.size() + 1];
        for (int i = 0; i < lostMana.size(); i++) {
            reservedMana[i + 1] = reservedMana[i] + lostMana.get(i);
        }
        final Integer fixedTaps = tap == null ? Integer.valueOf(0) : tap.convertAmount();
        final Integer nonManaMax = price.costs().getMaxForNonManaX(ability, payer, false);
        int upper = nonManaMax == null ? Integer.MAX_VALUE : nonManaMax;
        final long budget = supply.total - colors - price.mana().getGenericCost();
        final long ceiling = (budget + price.genericDiscount()) / price.mana().countX();
        upper = (int) Math.min(upper, Math.max(0, ceiling));
        int lower = 0;
        while (lower <= upper) {
            final int x = lower + (upper - lower) / 2;
            final int count = fixedTaps == null ? x : fixedTaps;
            if (count <= lostMana.size()) {
                final long spendable = supply.total - reservedMana[count];
                final long discount = spendable >= price.discountFloor() ? price.genericDiscount() : 0;
                if ((long) x * price.mana().countX() <= budget - reservedMana[count] + discount) {
                    if (x == upper) {
                        return x;
                    }
                    lower = x + 1;
                    continue;
                }
            }
            upper = x - 1;
        }
        return upper < 0 ? null : upper;
    }

    private static boolean simplePermanentType(final CostPart part) {
        return part.getType().matches("[A-Za-z]+(?:\\.Other)?(?:;[A-Za-z]+(?:\\.Other)?)*")
                && !part.getType().contains("X") && !Set.of("OriginalHost", "CARDNAME").contains(part.getType());
    }

    private static boolean usesOtherPayment(final SpellAbility cast) {
        final Card host = cast.getHostCard();
        final var permission = cast.getMayPlay();
        return cast.hasParam("TapCreaturesForMana") || cast.hasParam("ManaRestriction") || cast.hasParam("ManaConversion")
                || host.getStaticAbilities().stream().anyMatch(st -> st.checkConditions(StaticAbilityMode.ManaRestriction))
                || cast.getPayCosts().getMaxWaterbend() != null || (permission != null
                        && (permission.hasParam("MayPlayIgnoreColor") || permission.hasParam("MayPlayIgnoreType")
                        || permission.hasParam("MayPlaySnowIgnoreColor")))
                || host.hasKeyword(Keyword.ASSIST) || host.hasKeyword(Keyword.CONVOKE)
                || host.hasKeyword(Keyword.DELVE) || host.hasKeyword(Keyword.IMPROVISE);
    }

    private static ManaSupply manaSupply(final Player payer, final Card reserved, final boolean activation) {
        final ManaSupply supply = new ManaSupply(activation);
        for (final byte color : ManaAtom.MANATYPES) {
            if (payer.getManaPool().getPossibleColorUses(color) != color) {
                return null;
            }
        }
        if (payer.getManaPool().isSnowForColor()) {
            return null;
        }
        for (final Mana mana : payer.getManaPool()) {
            if (mana.isRestricted() || mana.triggersWhenSpent()) {
                return null;
            }
            supply.add(1, mana.getColor());
        }
        final Game game = payer.getGame();
        if (game.getTriggerHandler().getDelayedTriggersSnapshot().stream().anyMatch(ManaXQuote::isManaTrigger)) {
            return null;
        }
        for (final Card card : game.getCardsIn(ZoneType.STATIC_ABILITIES_SOURCE_ZONES)) {
            if (card.isFaceDown() && card.isInZone(ZoneType.Exile) && card.getOwner() != payer) {
                continue;
            }
            if (hasOtherManaRules(game, card)) {
                return null;
            }
            if (card.equals(reserved)) {
                // The source cannot tap twice, but it could still produce mana without
                // tapping, including by untapping or removing a counter.
                if (card.getManaAbilities().anyMatch(ma -> !ma.isSuppressed()
                        && (ma.getPayCosts() == null || !ma.getPayCosts().hasTapCost()))) {
                    return null;
                }
            } else if (!card.getManaAbilities().isEmpty()) {
                if (card.getController() == payer ? !addSource(card, payer, supply) : hasSharedManaSource(card, payer)) {
                    return null;
                }
            }
        }
        // Only the payer's hand can supply abilities here. An opponent's hidden
        // cards must not affect whether the host presents a public bound.
        for (final Card card : payer.getCardsIn(ZoneType.Hand)) {
            if (!addSource(card, payer, supply)) {
                return null;
            }
        }
        return supply;
    }

    private static boolean hasOtherManaRules(final Game game, final Card card) {
        final Zone zone = game.getZoneOf(card);
        return card.getTriggers().stream().anyMatch(trigger -> isManaTrigger(trigger) && activeHere(trigger, zone))
                || card.getReplacementEffects().stream().anyMatch(replacement -> replacement.getMode() == ReplacementType.ProduceMana
                        && activeHere(replacement, zone))
                || card.getStaticAbilities().stream().anyMatch(st -> st.checkConditions(StaticAbilityMode.ManaConvert)
                        || st.checkConditions(StaticAbilityMode.CantBeActivated));
    }

    private static boolean activeHere(final TriggerReplacementBase rule, final Zone zone) {
        if (zone == null || rule.isSuppressed() || !rule.zonesCheck(zone)) {
            return false;
        }
        return switch (zone.getZoneType()) {
            case Battlefield, Command, Stack -> true;
            default -> rule.getActiveZone() != null && rule.getActiveZone().contains(zone.getZoneType());
        };
    }

    private static boolean isManaTrigger(final Trigger trigger) {
        return trigger.getMode() == TriggerType.TapsForMana || trigger.getMode() == TriggerType.ManaAdded;
    }

    private static boolean hasSharedManaSource(final Card source, final Player payer) {
        for (final SpellAbility ability : source.getManaAbilities()) {
            if (!ability.isSuppressed() && ability.hasParam("Activator")) {
                final SpellAbility probe = ability.copy(source, payer, true);
                if (probe.getRestrictions().checkZoneRestrictions(source, probe)
                        && probe.getRestrictions().checkActivatorRestrictions(source, probe)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean addSource(final Card card, final Player payer, final ManaSupply supply) {
        byte choices = 0;
        TapMana multiple = null;
        for (final SpellAbility ability : card.getManaAbilities()) {
            final Cost cost = ability.getPayCosts();
            if (ability.isSuppressed()) {
                continue;
            }
            // Only default battlefield activations are used here. A non-battlefield source's
            // ordinary tap ability is inert (for example, lands still in hand).
            if (!card.isInPlay() && !ability.hasParam("ActivationZone")) {
                continue;
            }
            if (cost == null || !cost.hasTapCost() || !cost.hasOnlySpecificCostType(CostTap.class)
                    || !SIMPLE_MANA_PARAMS.containsAll(ability.getMapParams().keySet())) {
                return false;
            }
            if (!card.canTap() || card.isAbilitySick()) {
                continue;
            }
            final SpellAbility probe = ability.copy(card, payer, true);
            if (!probe.canPlay() || !probe.checkRestrictions(payer)) {
                continue;
            }
            if (!CostAdjustment.adjust(probe.getPayCosts(), probe, false).hasOnlySpecificCostType(CostTap.class)) {
                return false;
            }
            final TapMana output = tapMana(ability, probe);
            if (output == null) {
                return false;
            }
            if (output.amount == 1 && multiple == null) {
                choices |= output.colors;
            } else if (output.amount > 1 && choices == 0 && multiple == null) {
                multiple = output;
            } else if (output.amount != 0) {
                return false;
            }
        }
        if (multiple != null || choices != 0) {
            final TapMana output = multiple != null ? multiple : new TapMana(1, choices);
            supply.add(output.amount, output.colors);
            if (supply.sources != null) {
                supply.sources.put(card, output.amount);
            }
        }
        return true;
    }

    private static TapMana tapMana(final SpellAbility ability, final SpellAbility probe) {
        final AbilityManaPart part = ability.getManaPart();
        if (ability.getApi() != ApiType.Mana || ability.getSubAbility() != null || part == null
                || part.isSpecialMana() || !part.getManaRestrictions().isEmpty() || !part.getExtraManaRestriction().isEmpty()
                || part.getTriggersWhenSpent() || !probe.getParamOrDefault("Amount", "1").matches("[0-9]+")) {
            return null;
        }
        final int amount = probe.amountOfManaGenerated(false);
        if (part.isAnyMana()) {
            return new TapMana(amount, ManaAtom.ALL_MANA_COLORS);
        }
        if (part.isComboMana()) {
            final String options = part.getComboColors(probe);
            if (options.isBlank()) {
                return new TapMana(0, (byte) 0);
            }
            byte colors = 0;
            for (final String option : options.split(" ")) {
                colors |= ManaAtom.fromName(option);
            }
            return colors == 0 ? null : new TapMana(amount, colors);
        }
        final String produced = part.mana(probe);
        final byte color = ManaAtom.fromName(produced);
        return produced.matches("[WUBRGC]") ? new TapMana(amount, color) : null;
    }

    private record TapMana(int amount, byte colors) {
    }

    private static final class ManaSupply {
        private final List<Byte> colors = new ArrayList<>();
        private final Map<Card, Integer> sources;
        private long total;

        private ManaSupply(final boolean activation) {
            sources = activation ? new HashMap<>() : null;
        }

        private void add(final int amount, final byte mask) {
            total += amount;
            // Several mana of one chosen color can always pay generic. Only claim a bound if
            // the fixed colored symbols can be paid without relying on that grouped choice.
            if (amount == 1 || Integer.bitCount(mask) == 1) {
                for (int i = 0; i < amount; i++) {
                    colors.add(mask);
                }
            }
        }
    }
}
