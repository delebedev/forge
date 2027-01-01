package forge.ai;

import com.google.common.collect.Multimap;
import forge.card.mana.ManaAtom;
import forge.card.mana.ManaCost;
import forge.card.mana.ManaCostShard;
import forge.game.GameActionUtil;
import forge.game.card.Card;
import forge.game.card.CardCollection;
import forge.game.card.CardCollectionView;
import forge.game.card.CardLists;
import forge.game.card.CardPredicates;
import forge.game.cost.Cost;
import forge.game.cost.CostPart;
import forge.game.cost.CostPartMana;
import forge.game.cost.CostSacrifice;
import forge.game.cost.CostTap;
import forge.game.mana.Mana;
import forge.game.mana.ManaCostBeingPaid;
import forge.game.mana.ManaPool;
import forge.game.player.Player;
import forge.game.spellability.AbilityManaPart;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

import java.util.*;
import java.util.stream.Collectors;

/**
 * What an automatic payment plans before {@link ComputerUtilMana} taps anything: which Phyrexian symbols cost life,
 * which permanents a sacrifice outlet gives up, and which floating mana it holds back to activate a filter.
 */
public final class ManaPaymentPlanning {
    private ManaPaymentPlanning() {
    }

    /** The test payment books filter output before its startup cost; an activation plan must fund it first. */
    static List<ComputerUtilMana.PaymentStep> orderFilterActivations(
            final List<ComputerUtilMana.PaymentStep> steps, final Player player,
            final SpellAbility spell, final ManaCostBeingPaid spellCost) {
        if (steps.stream().noneMatch(step -> ComputerUtilMana.getManaToActivate(step.ability()) > 0)) {
            return steps;
        }
        final ManaPool pool = player.getManaPool();
        final List<Mana> available = new ArrayList<>();
        pool.forEach(available::add);
        final Map<ComputerUtilMana.PaymentStep, List<Mana>> output = new IdentityHashMap<>();
        steps.forEach(step -> output.put(step, predictedMana(step, player)));
        final List<ComputerUtilMana.PaymentStep> pending = new ArrayList<>(steps);
        final List<ComputerUtilMana.PaymentStep> ordered = new ArrayList<>(steps.size());
        while (!pending.isEmpty()) {
            boolean added = false;
            List<Mana> surplus = null;
            for (final Iterator<ComputerUtilMana.PaymentStep> it = pending.iterator(); it.hasNext();) {
                final ComputerUtilMana.PaymentStep step = it.next();
                final SpellAbility ability = step.ability();
                if (ComputerUtilMana.getManaToActivate(ability) > 0) {
                    if (surplus == null) {
                        // Prefer future output for the spell; leave already floating mana to fund a filter
                        // unless the spell needs it (for example, {U} outside a filter that adds {R}{G}).
                        surplus = new ArrayList<>();
                        for (final ComputerUtilMana.PaymentStep later : pending) {
                            surplus.addAll(output.get(later));
                        }
                        surplus.addAll(available);
                        if (!spendMana(surplus, spell, new ManaCostBeingPaid(spellCost), pool)) {
                            return steps;
                        }
                    }
                    if (!fundFilter(available, surplus, ability, pool)) {
                        continue;
                    }
                }
                available.addAll(output.get(step));
                ordered.add(step);
                it.remove();
                added = true;
                break;
            }
            if (!added) {
                // Some predictions omit information such as the chosen mana restriction. Preserve the
                // original plan when its predicted output cannot establish the startup order.
                return steps;
            }
        }
        return ordered;
    }

    private static List<Mana> predictedMana(final ComputerUtilMana.PaymentStep step, final Player player) {
        final SpellAbility ability = step.ability();
        final AbilityManaPart manaPart = ability.getAllManaParts().stream().findFirst().orElse(null);
        final String output = "S".equals(step.produced()) ? GameActionUtil.generatedTotalMana(ability) : step.produced();
        final List<Mana> mana = new ArrayList<>();
        for (final String symbol : output.split(" ")) {
            final boolean numeric = !symbol.isEmpty() && Character.isDigit(symbol.charAt(0));
            final int count = numeric ? Integer.parseInt(symbol) : 1;
            final byte color = numeric ? ManaAtom.COLORLESS : ManaAtom.fromName(symbol);
            for (int i = 0; i < count && color != 0; i++) {
                mana.add(new Mana(color, ability.getHostCard(), manaPart, player));
            }
        }
        return mana;
    }

    private static boolean fundFilter(final List<Mana> available, final List<Mana> surplus,
            final SpellAbility filter, final ManaPool pool) {
        final Set<Mana> unreserved = Collections.newSetFromMap(new IdentityHashMap<>());
        unreserved.addAll(surplus);
        final List<Mana> funding = available.stream().filter(unreserved::contains).collect(Collectors.toList());
        if (!spendMana(funding, filter, new ManaCostBeingPaid(filter.getPayCosts().getCostMana().getMana()), pool)) {
            return false;
        }
        funding.forEach(unreserved::remove);
        available.removeIf(unreserved::contains);
        return true;
    }

    private static boolean spendMana(final List<Mana> available, final SpellAbility ability,
            final ManaCostBeingPaid cost, final ManaPool pool) {
        final List<Mana> left = new ArrayList<>(available);
        left.removeIf(mana -> mana.meetsManaRestrictions(ability)
                && ability.allowsPayingWithShard(mana.getSourceCard(), mana.getColor())
                && cost.isNeeded(mana, pool) && cost.payMana(mana, pool));
        if (!cost.isPaid()) {
            return false;
        }
        available.clear();
        available.addAll(left);
        return true;
    }

    /**
     * Whether the mana of a spell whose X is announced only for an X-sized sacrifice, such as "sacrifice any
     * number" with a cost reduction per sacrifice, can be paid at some X the sacrifice can pay. Tries each X
     * from the largest {@link Cost#getMaxForNonManaX} allows down to 1 on a copy, so the reduction is counted;
     * {@code sa} keeps X unannounced.
     * <p>
     * Mana is paid before the sacrifice, so a permanent the sacrifice takes may still tap for mana, but one
     * whose mana ability sacrifices itself (a Treasure) cannot both pay and be sacrificed. At each X the other
     * permanents are sacrificed first, then self-sacrificing ones that make only colourless mana, and those
     * still needed are marked used to pay for the test. A mana ability that sacrifices another permanent
     * (Ashnod's Altar) could spend one the cost needs, so with one on the battlefield this answers false.
     */
    public static boolean canPayManaCostAtSomeSacrificeX(final SpellAbility sa, final Player ai, final int extraMana, final boolean effect) {
        final Cost cost = sa.getPayCosts();
        if (cost == null || sa.getXManaCostPaid() != null || sa.costHasManaX() || !cost.hasXInAnyCostPart()
                || !"Count$xPaid".equals(sa.getSVar("X"))) {
            return false;
        }
        final Integer maxX = cost.getMaxForNonManaX(sa, ai, effect);
        if (maxX == null || maxX <= 0) {
            return false;
        }
        final CardCollectionView battlefield = ai.getCardsIn(ZoneType.Battlefield);
        for (final Card c : battlefield) {
            for (final SpellAbility ma : c.getManaAbilities()) {
                if (ManaSacrifice.isSacrificeMana(ma)) {
                    return false;
                }
            }
        }
        final Set<Card> victims = new LinkedHashSet<>();
        for (final CostPart part : cost.getCostParts()) {
            if (part instanceof CostSacrifice && "X".equals(part.getAmount()) && !part.payCostFromSource()) {
                victims.addAll(CardLists.filter(CardLists.getValidCards(battlefield, part.getType().split(";"), ai, sa.getHostCard(), sa),
                        CardPredicates.canBeSacrificedBy(sa, effect)));
            }
        }
        final List<Card> selfSacrificing = new ArrayList<>();
        int others = 0;
        for (final Card c : victims) {
            // only a source that could pay now competes with the sacrifice; a tapped Treasure is free to sacrifice
            if (c.getManaAbilities().anyMatch(ma -> sacrificesItself(ma) && canActivateNow(ma, ai))) {
                selfSacrificing.add(c);
            } else {
                others++;
            }
        }
        selfSacrificing.sort(Comparator.comparing(c -> makesColoredMana(c, ai)));
        for (int x = maxX; x >= 1; x--) {
            final SpellAbility probe = sa.copy(sa.getHostCard(), ai, true);
            probe.setXManaCostPaid(x);
            final List<Card> reserved = selfSacrificing.subList(0, Math.min(selfSacrificing.size(), Math.max(0, x - others)));
            final Map<Card, Boolean> wasUsed = new HashMap<>();
            for (final Card c : reserved) {
                wasUsed.put(c, c.isUsedToPay());
                c.setUsedToPay(true);
            }
            try {
                if (ComputerUtilMana.canPayManaCost(probe, ai, extraMana, effect)) {
                    return true;
                }
            } finally {
                wasUsed.forEach(Card::setUsedToPay);
            }
        }
        return false;
    }

    static boolean canActivateNow(final SpellAbility ma, final Player ai) {
        ma.setActivatingPlayer(ai);
        return ma.canPlay();
    }

    static boolean makesColoredMana(final Card c, final Player ai) {
        return c.getManaAbilities().anyMatch(ma -> ComputerUtilMana.producedColors(ma, ai) != 0);
    }

    /** Whether {@code payer} may pay {@code shard} with 2 life: Phyrexian mana, or a black symbol under PayLifeInsteadOf:B. */
    static boolean isPayableWithLife(final ManaCostShard shard, final Player payer) {
        return shard.isPhyrexian() || (shard.isBlack() && payer.hasKeyword("PayLifeInsteadOf:B"));
    }

    /**
     * A payment spends mana on a Phyrexian symbol whenever a source pays it, so a source the rest of the cost needs
     * can go to it: Dismember ({1}{B/P}{B/P}) with two Swamps leaves {1} unpaid. When the cost can't be paid that
     * way, this pays the fewest symbols with 2 life each that leaves the rest payable, and takes them off the cost
     * (the life is paid for real unless {@code test}). A black symbol counts while the payer may pay life for {B}.
     * Returns whether it took a split: the rest of the cost is then to be paid with mana alone.
     */
    static boolean payLifeWhereManaFallsShort(final ManaCostBeingPaid cost, final SpellAbility sa, final Player ai,
            final boolean test, final boolean checkPlayable, final boolean effect) {
        if (cost.isPaid() || cost.isPayWithManaOnly() || sa.isOffering() || sa.isEmerge()) {
            return false;
        }
        final List<ManaCostShard> shards = new ArrayList<>();
        for (final ManaCostShard shard : cost.getDistinctShards()) {
            if (isPayableWithLife(shard, ai)) {
                shards.add(shard);
            }
        }
        if (shards.isEmpty() || ComputerUtilMana.payManaCost(new ManaCostBeingPaid(cost), sa, ai, true, checkPlayable, effect, Collections.emptyMap(), true) != null) {
            return false;
        }
        // every split of the symbols into life and mana, fewest paid with life first
        final int[] counts = new int[shards.size()];
        int[] best = null;
        int bestLife = Integer.MAX_VALUE;
        while (true) {
            int i = 0;
            while (i < counts.length && counts[i] == cost.getUnpaidShards(shards.get(i))) {
                counts[i++] = 0;
            }
            if (i == counts.length) {
                break;
            }
            counts[i]++;
            int life = 0;
            for (final int n : counts) {
                life += 2 * n;
            }
            if (life >= bestLife || !ComputerUtilMana.canPayLifeForManaShard(ai, sa, life)) {
                continue;
            }
            // the rest pays no further symbol with life, so the split's life is all the payment takes
            final ManaCostBeingPaid rest = new ManaCostBeingPaid(cost);
            rest.setPayWithManaOnly(true);
            for (int k = 0; k < counts.length; k++) {
                rest.decreaseShard(shards.get(k), counts[k]);
            }
            if (ComputerUtilMana.payManaCost(rest, sa, ai, true, checkPlayable, effect, Collections.emptyMap(), true) != null) {
                best = counts.clone();
                bestLife = life;
            }
        }
        if (best == null) {
            return false;
        }
        for (int k = 0; k < best.length; k++) {
            cost.decreaseShard(shards.get(k), best[k]);
            if (!test && shards.get(k).isPhyrexian()) {
                for (int n = 0; n < best[k]; n++) {
                    sa.setSpendPhyrexianMana(true);
                }
            }
        }
        if (!test) {
            ai.payLife(bestLife, sa, false);
        }
        return true;
    }

    /** Keep an outlet alive only when the complete payment plan needs another activation from it. */
    static Map<SpellAbility, Integer> planRepeatableSacrificeUses(final ManaCostBeingPaid cost, final SpellAbility sa,
            final Player ai, final boolean checkPlayable, final boolean effect, final Map<Card, Integer> caps) {
        if (cost.getConvertedManaCost() < 2 || sa.isManaAbility() || sa.isOffering() || sa.isEmerge()
                || ai.getCardsIn(ZoneType.Battlefield).stream().flatMap(card -> card.getManaAbilities().stream())
                    .noneMatch(ability -> ManaSacrifice.isSacrificeMana(ability) && hasRepeatableSacrificeCost(ability))) {
            return Collections.emptyMap();
        }

        final List<ComputerUtilMana.PaymentStep> steps = new ArrayList<>();
        if (ComputerUtilMana.payManaCost(new ManaCostBeingPaid(cost), sa, ai, true, checkPlayable, effect, caps, true,
                steps, Collections.emptyMap()) == null) {
            return Collections.emptyMap();
        }
        final Map<SpellAbility, Integer> uses = new HashMap<>();
        for (final ComputerUtilMana.PaymentStep step : steps) {
            if (ManaSacrifice.isSacrificeMana(step.ability()) && hasRepeatableSacrificeCost(step.ability())) {
                uses.merge(step.ability(), 1, Integer::sum);
            }
        }
        return uses;
    }

    /**
     * Whether {@code cost} still needs mana after what this sacrifice outlet makes is spent on it: only then is a mana
     * source worth keeping from the sacrifice. Phyrexian Tower's {B}{B} pays all of Bad Moon, so Llanowar Elves is
     * no reason to give up a bigger creature.
     */
    static boolean needsManaAfter(final ManaCostBeingPaid cost, final SpellAbility outlet, final Player ai,
            final ManaCostShard toPay) {
        final ManaCostBeingPaid after = new ManaCostBeingPaid(cost);
        ComputerUtilMana.payMultipleMana(after, ComputerUtilMana.predictManaReplacement(outlet, ai, toPay), ai);
        return !after.isPaid();
    }

    /** Plan distinct sacrifices without paying costs or changing the live battlefield. */
    static CardCollection planManaSacrifices(final SpellAbility ability, final Player player,
            final CardCollection reserved, final boolean effect, final CardCollectionView keep) {
        final CardCollection selected = new CardCollection();
        for (final CostPart part : ability.getPayCosts().getCostParts()) {
            if (!(part instanceof CostSacrifice sacrifice)) {
                continue;
            }
            // Other sacrifice shapes retain the one-activation estimate.
            if (!sacrifice.getAmount().matches("[1-9][0-9]*") ||
                    sacrifice.getType().contains("WithDifferentNames") ||
                    sacrifice.getType().equals("OriginalHost")) {
                continue;
            }
            final Card host = ability.getHostCard();
            CardCollection choices = sacrifice.payCostFromSource() ? new CardCollection(host) :
                    CardLists.getValidCards(player.getCardsIn(ZoneType.Battlefield),
                            sacrifice.getType().split(";"), player, host, ability);
            choices = CardLists.filter(choices, c -> !reserved.contains(c) && !selected.contains(c) &&
                    c.canBeSacrificedBy(ability, effect));
            final int amount = sacrifice.getAbilityAmount(ability);
            if (choices.size() < amount) {
                return null;
            }
            // The real payment's choice: the host last as when the outlet is used again (Krark-Clan Ironworks gives up
            // Seat of the Synod before itself), then the mana sources still needed (Phyrexian Tower sacrifices the
            // token and keeps Generator Servant to pay {C}{C}).
            for (int i = 0; i < amount; i++) {
                CardCollection others = new CardCollection(choices);
                others.remove(host);
                if (others.isEmpty()) {
                    others = choices;
                }
                final CardCollection unkept = CardLists.filter(others, c -> !keep.contains(c));
                final Card victim = ManaSacrifice.chooseFodder(player, unkept.isEmpty() ? others : unkept);
                choices.remove(victim);
                selected.add(victim);
            }
        }
        return selected;
    }

    static boolean hasRepeatableSacrificeCost(final SpellAbility ability) {
        final List<CostPart> parts = ability.getPayCosts().getCostParts();
        final List<CostPart> sacrifices = parts.stream().filter(CostSacrifice.class::isInstance).collect(Collectors.toList());
        // a mana ability's own tap is inherent, so only the sacrifice decides whether it can repeat
        final boolean onlyTapAndOneSacrifice = sacrifices.size() == 1
                && parts.stream().allMatch(p -> p instanceof CostTap || p instanceof CostSacrifice);
        if (!onlyTapAndOneSacrifice) {
            return false;
        }
        final CostSacrifice sacrifice = (CostSacrifice) sacrifices.get(0);
        return !sacrifice.payCostFromSource() && sacrifice.getAmount().matches("[1-9][0-9]*") &&
                !sacrifice.getType().contains("WithDifferentNames") &&
                !sacrifice.getType().equals("OriginalHost") && ability.getSubAbility() == null &&
                ability.getRestrictions().getLimitToCheck() == null &&
                ability.getRestrictions().getGameLimitToCheck() == null &&
                !ability.isPwAbility() && !ability.isBoast() && !ability.isExhaust() && !ability.isPowerUp();
    }

    /** Whether this mana ability sacrifices its own host as part of its cost. */
    static boolean sacrificesItself(final SpellAbility ability) {
        return ability.getPayCosts().getCostParts().stream()
                .filter(CostSacrifice.class::isInstance)
                .map(CostSacrifice.class::cast)
                .anyMatch(CostSacrifice::payCostFromSource);
    }

    /** The least floating mana that still activates a filter among {@code sources}, held back from the cost; 0 without one. */
    static int minimumActivationMana(final Multimap<ManaCostShard, SpellAbility> sources) {
        if (sources == null) {
            return 0;
        }
        // a color fixer adds no net mana, so holding mana for it only strands what the payment already has
        return sources.values().stream()
                .filter(ManaPaymentPlanning::isNetPositiveFilter)
                .mapToInt(ComputerUtilMana::getManaToActivate)
                .filter(amount -> amount > 0)
                .min().orElse(0);
    }

    static boolean canSpendReservedMana(final ManaPool manaPool, final SpellAbility paidFor,
            final ManaCostBeingPaid cost, final Multimap<ManaCostShard, SpellAbility> sources,
            final Mana mana) {
        if (!mana.meetsManaRestrictions(paidFor)
                || !paidFor.allowsPayingWithShard(mana.getSourceCard(), mana.getColor())
                || !cost.isNeeded(mana, manaPool)) {
            return false;
        }
        final ManaCostBeingPaid afterPayment = new ManaCostBeingPaid(cost);
        afterPayment.payMana(mana, manaPool);
        for (ManaCostShard shard : cost.getDistinctShards()) {
            // Startup mana must not strand a required color that the paid filters cannot supply.
            if (!shard.isGeneric() && afterPayment.getUnpaidShards(shard) < cost.getUnpaidShards(shard)
                    && (sources == null || sources.get(shard).stream().noneMatch(s -> ComputerUtilMana.getManaToActivate(s) > 0))) {
                return true;
            }
        }
        return false;
    }

    /** {@link ManaPool#payManaFromAbility}, holding back {@code manaToReserve} to activate the next filter. */
    static void payManaFromAbility(final ManaPool manaPool, final SpellAbility paidFor,
            final ManaCostBeingPaid cost, final SpellAbility payment, final int manaToReserve,
            final Multimap<ManaCostShard, SpellAbility> sourcesForShards) {
        boolean used = false;
        for (AbilityManaPart manaPart : payment.getAllManaParts()) {
            for (Mana mana : manaPart.getLastManaProduced()) {
                if (manaPool.totalMana() <= manaToReserve
                        && !canSpendReservedMana(manaPool, paidFor, cost, sourcesForShards, mana)) {
                    continue;
                }
                if (!paidFor.allowsPayingWithShard(manaPart.getSourceCard(), mana.getColor())) {
                    continue;
                }
                // the pool loop may spend this mana later, so the ability still pays for the cost
                used = true;
                if (manaPool.tryPayCostWithMana(paidFor, cost, mana, false)) {
                    paidFor.getPayingMana().add(mana);
                }
            }
        }
        if (used) {
            paidFor.getPayingManaAbilities().add(payment);
        }
    }

    /** A filter that produces more mana than it costs, so activating it adds mana to the payment. */
    static boolean isNetPositiveFilter(final SpellAbility ma) {
        final Cost cost = ma.getPayCosts();
        if (cost == null || !cost.hasManaCost()) {
            return false;
        }
        return ComputerUtilMana.isFilterManaAbility(ma) && !ComputerUtilMana.onlyFixesColor(ma);
    }

    /** Whether the mana one filter produced can pay another filter's activation cost. */
    static boolean producedCoversActivation(final String produced, final ManaCost activation) {
        if (activation == null || activation.getCMC() <= 0) {
            return true;
        }
        final List<String> pool = new ArrayList<>();
        if (!produced.isEmpty()) {
            pool.addAll(Arrays.asList(produced.split(" ")));
        }
        for (final ManaCostShard shard : activation) {
            if (shard.isGeneric() || shard == ManaCostShard.COLORLESS || shard == ManaCostShard.X) {
                continue;
            }
            boolean paid = false;
            for (final String option : shard.toShortString().split("/")) {
                if (pool.remove(option)) {
                    paid = true;
                    break;
                }
            }
            if (!paid) {
                return false;
            }
        }
        return pool.size() >= activation.getGenericCost();
    }

    /**
     * Whether a mana ability can pay toward an ability of its own card, as Cactus Preserve's {T}: Add pays for its {3}.
     * Not for a spell, which leaves its zone before its cost is paid, nor when the mana ability does more to the card
     * than tap it, nor when another part of the cost uses the card before the mana is paid (its own {T}).
     */
    static boolean canPayOwnAbility(final SpellAbility ma, final SpellAbility sa) {
        final Cost cost = sa.getPayCosts();
        if (sa.isSpell() || cost == null || ma.getPayCosts() == null) {
            return false;
        }
        for (final CostPart part : ma.getPayCosts().getCostParts()) {
            if (!(part instanceof CostPartMana) && !(part instanceof CostTap)) {
                return false;
            }
        }
        final CostPartMana mana = cost.getCostMana();
        final int manaOrder = mana == null ? 0 : mana.paymentOrder();
        for (final CostPart part : cost.getCostParts()) {
            if (part != mana && (part instanceof CostTap || part.payCostFromSource()) && part.paymentOrder() <= manaOrder) {
                return false;
            }
        }
        return true;
    }

    /**
     * Convoke's coloured part: takes from {@code creatures} those that pay a coloured symbol and adds them to
     * {@code convoke}. Pays as many symbols as the creatures can (a maximum matching): giving each symbol the first
     * creature of its colour can spend a two-colour creature on the symbol a one-colour creature could pay, and leave
     * the other symbol unpaid.
     */
    static void convokeColoredSymbols(final ManaCost cost, final List<Card> creatures, final Map<Card, ManaCostShard> convoke) {
        final List<ManaCostShard> shards = new ArrayList<>();
        final List<Byte> requirements = new ArrayList<>();
        for (final ManaCostShard toPay : cost) {
            if (!toPay.isSnow() && !toPay.isColorless() && toPay.getColorMask() != 0) {
                shards.add(toPay);
                requirements.add(toPay.getColorMask());
            }
        }
        final List<Card> candidates = new ArrayList<>(creatures);
        final List<Byte> colors = new ArrayList<>();
        for (final Card c : candidates) {
            colors.add(c.getColor().getColor());
        }
        final int[] paidShard = ManaSourceAllocation.assignColoredPips(requirements, colors);
        for (int i = 0; i < candidates.size(); i++) {
            if (paidShard[i] >= 0) {
                convoke.put(candidates.get(i), shards.get(paidShard[i]));
                creatures.remove(candidates.get(i));
            }
        }
    }
}
