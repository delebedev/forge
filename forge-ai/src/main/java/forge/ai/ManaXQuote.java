package forge.ai;

import forge.card.mana.ManaAtom;
import forge.card.mana.ManaCost;
import forge.card.mana.ManaCostShard;
import forge.game.Game;
import forge.game.TriggerReplacementBase;
import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.cost.Cost;
import forge.game.cost.CostAdjustment;
import forge.game.cost.CostTap;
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
import java.util.List;
import java.util.Set;

/**
 * A read-only quote at the X announcement of a cast, after its optional costs are chosen.
 * A null component means the corresponding answer is unknown. This is not an automatic payment plan.
 */
public record ManaXQuote(Integer maximum, Integer genericReduction) {
    private static final Set<String> SIMPLE_MANA_PARAMS = Set.of(
            "AB", "Cost", "Produced", "Amount", "SpellDescription", "StackDescription", "Secondary");

    public static ManaXQuote forCast(final SpellAbility cast, final Player payer) {
        final CostAdjustment.ManaXPrice price = CostAdjustment.quoteManaX(cast, payer);
        if (price == null) {
            return new ManaXQuote(null, null);
        }
        return new ManaXQuote(maximum(cast, payer, price), price.genericReductionOfX());
    }

    private static Integer maximum(final SpellAbility cast, final Player payer, final CostAdjustment.ManaXPrice price) {
        if (!price.onlyMana() || usesOtherPayment(cast) || payer.hasKeyword("PayLifeInsteadOf:B") || payer.hasKeyword("Piracy")) {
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
        final ManaSupply supply = manaSupply(payer);
        if (supply == null || !ManaSourceAllocation.canPayColoredPips(required, supply.colors)) {
            return null;
        }
        final long generic = supply.total - required.size() - mana.getGenericCost() + price.genericDiscount();
        return generic < 0 ? null : (int) Math.min(Integer.MAX_VALUE, generic / mana.countX());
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

    private static ManaSupply manaSupply(final Player payer) {
        final ManaSupply supply = new ManaSupply();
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
            if (!card.getManaAbilities().isEmpty()) {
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
        if (multiple != null) {
            supply.add(multiple.amount, multiple.colors);
        } else if (choices != 0) {
            supply.add(1, choices);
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
        private long total;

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
