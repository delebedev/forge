package forge.ai;

import com.google.common.collect.Lists;
import forge.ai.simulation.SimulationTest;
import forge.card.mana.ManaAtom;
import forge.card.mana.ManaCost;
import forge.card.mana.ManaCostParser;
import forge.card.mana.ManaCostShard;
import forge.game.Game;
import forge.game.ability.AbilityFactory;
import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.card.CardCollection;
import forge.game.card.CardCollectionView;
import forge.game.card.CardLists;
import forge.game.card.CounterEnumType;
import forge.game.mana.Mana;
import forge.game.mana.ManaCostBeingPaid;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import forge.gamesimulationtests.util.PlayerControllerForTests;
import org.mockito.MockedStatic;
import org.testng.annotations.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

/**
 * Whether {@link ComputerUtilMana} can pay a cost with a source, and how much mana the source makes.
 * {@link ComputerUtilManaOrderTest} covers which source pays when several could.
 * A test payment counts a mana ability that sacrifices another permanent once for each permanent it can sacrifice.
 * A source that removes X counters to make mana removes only as many as the other sources leave unpaid.
 */
public class ComputerUtilManaTest extends SimulationTest {

    /** A player with these permanents and this many 2/2 tokens, in their own main phase. */
    private Player sacrificeBoard(final int tokens, final String... permanents) {
        Game game = initAndCreateGame();
        final Player p = game.getPlayers().get(1);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN2, p);
        for (final String name : permanents) {
            addCard(name, p);
        }
        addTokens("b_2_2_zombie", tokens, p);
        return p;
    }

    private boolean canPay(final Player p, final String spell) {
        final SpellAbility sa = addCardToZone(spell, p, ZoneType.Hand).getFirstSpellAbility();
        sa.setActivatingPlayer(p);
        return ComputerUtilMana.canPayManaCost(sa, p, 0, false);
    }

    private void payForReal(final Player p, final String manaCost) {
        final SpellAbility sa = addCardToZone("Grizzly Bears", p, ZoneType.Hand).getFirstSpellAbility();
        sa.setActivatingPlayer(p);
        final ManaCostBeingPaid cost = new ManaCostBeingPaid(new ManaCost(new ManaCostParser(manaCost)));
        assertTrue(ComputerUtilMana.payManaCost(cost, sa, p, false) && cost.isPaid());
    }

    @Test
    public void rejectedLotusesShareOneManaSourceScan() {
        final Player player = sacrificeBoard(0, "Black Lotus", "Black Lotus");
        final Card bloom = addCard("Lotus Bloom", player);
        final SpellAbility wheel = addCardToZone("Wheel of Fortune", player, ZoneType.Hand).getFirstSpellAbility();
        wheel.setActivatingPlayer(player);

        try (MockedStatic<ComputerUtilMana> mana = mockStatic(ComputerUtilMana.class, CALLS_REAL_METHODS)) {
            assertFalse(ComputerUtilMana.canPayManaCost(wheel, player, 0, false));
            // One scan to find payment candidates and one to decide whether to spend a Lotus.
            mana.verify(() -> ComputerUtilMana.getAvailableManaSources(player, true), times(2));
        }

        bloom.setTapped(true);
        assertTrue(ComputerUtilMana.canPayManaCost(wheel, player, 0, false),
                "a new payment reevaluates the heuristic with two available sources");
    }

    @Test
    public void sacrificeSourceIsUsedOncePerFodder() {
        // Phyrexian Altar with three tokens pays for a three-drop on its own, but not for a four-drop
        final Player p = sacrificeBoard(3, "Phyrexian Altar");
        assertTrue(canPay(p, "Centaur Courser"), "{2}{G} with three tokens to sacrifice");
        assertFalse(canPay(p, "Hill Giant"), "{3}{R} needs a fourth token");
    }

    @Test
    public void autoPaymentKeepsOutletForTheSecondSacrifice() {
        payWithProspector("Goblin Instigator", true);
    }

    @Test
    public void autoPaymentKeepsPreferenceWhenTheOutletIsOnlyUsedOnce() {
        payWithProspector("Raging Goblin", false);
    }

    private void payWithProspector(final String spellName, final boolean usesPiker) {
        final Player p = sacrificeBoard(0, "Skirk Prospector", "Goblin Piker");
        final Card prospector = p.getCardsIn(ZoneType.Battlefield).get(0);
        final Card piker = p.getCardsIn(ZoneType.Battlefield).get(1);
        final SpellAbility spell = addCardToZone(spellName, p, ZoneType.Hand).getFirstSpellAbility();
        spell.setActivatingPlayer(p);
        p.dangerouslySetController(new PlayerControllerForTests(p.getGame(), p, p.getLobbyPlayer()));

        p.runWithController(() -> {
            assertFalse(p.isAI());
            final ManaCostBeingPaid cost = new ManaCostBeingPaid(spell.getPayCosts().getTotalMana());
            final List<ComputerUtilMana.PaymentStep> plan = ComputerUtilMana.getManaPaymentPlan(cost, spell, p, false);
            assertEquals(plan.size(), usesPiker ? 2 : 1);
            assertTrue(plan.stream().allMatch(step -> step.ability().getHostCard().equals(prospector)));
            assertTrue(ComputerUtilMana.payManaCost(cost, spell, p, false));
            assertTrue(cost.isPaid());
        }, new PlayerControllerAi(p.getGame(), p, p.getLobbyPlayer()));
        assertTrue(p.getCardsIn(ZoneType.Graveyard).contains(prospector));
        assertEquals(p.getCardsIn(ZoneType.Graveyard).contains(piker), usesPiker);
        assertEquals(p.getCardsIn(ZoneType.Battlefield).contains(piker), !usesPiker);
        assertEquals(p.getManaPool().totalMana(), 0);
    }

    @Test
    public void sacrificeSourceNeedsFodderForEachUse() {
        assertFalse(canPay(sacrificeBoard(2, "Phyrexian Altar"), "Centaur Courser"), "{2}{G} needs a third token");
    }

    @Test
    public void sacrificeSourceMakingTwoManaIsUsedOncePerFodder() {
        // Ashnod's Altar makes {C}{C} per token
        final Player p = sacrificeBoard(2, "Ashnod's Altar");
        assertTrue(canPay(p, "Juggernaut"), "{4} with two tokens to sacrifice");
        assertFalse(canPay(p, "Gilded Lotus"), "{5} needs a third token");
    }

    @Test
    public void selfSacrificeSourceIsNotAlsoFodder() {
        // Blood Pet makes mana by sacrificing itself, so it can't also be sacrificed to Phyrexian Altar
        final Player p = sacrificeBoard(2, "Phyrexian Altar", "Blood Pet");
        assertTrue(canPay(p, "Centaur Courser"), "{2}{G} from two tokens and Blood Pet");
        assertFalse(canPay(p, "Hill Giant"), "{3}{R} would count Blood Pet twice");
    }

    @Test
    public void zeroCostLimitedManaPaysForDivinationOnce() {
        final Player p = sacrificeBoard(0);
        final Card vivi = addCard("Vivi Ornitier", p);
        vivi.setCounters(CounterEnumType.P1P1, 2);
        final SpellAbility mana = vivi.getManaAbilities().get(0);
        mana.setActivatingPlayer(p);
        final Card island = addCard("Island", p);
        final SpellAbility divination = addCardToZone("Divination", p, ZoneType.Hand).getFirstSpellAbility();
        divination.setActivatingPlayer(p);
        final ManaCostBeingPaid cost = new ManaCostBeingPaid(divination.getPayCosts().getTotalMana());

        assertTrue(ComputerUtilMana.canPayManaCost(divination, p, 0, false));
        final List<ComputerUtilMana.PaymentStep> plan = ComputerUtilMana.getManaPaymentPlan(cost, divination, p, false);
        assertEquals(plan.size(), 2);
        final List<ComputerUtilMana.PaymentStep> viviPayments = plan.stream()
                .filter(step -> step.ability().getHostCard().equals(vivi)).collect(Collectors.toList());
        assertEquals(viviPayments.size(), 1);
        assertTrue(viviPayments.get(0).produced().matches("[UR] [UR]"));
        assertEquals(mana.getActivationsThisTurn(), 0);
        assertEquals(p.getManaPool().totalMana(), 0);
        assertFalse(island.isTapped());
        assertFalse(canPay(p, "Dismiss"), "the estimate cannot use Vivi twice");

        assertTrue(ComputerUtilMana.payManaCost(cost, divination, p, false) && cost.isPaid());
        assertEquals(mana.getActivationsThisTurn(), 1);
        assertFalse(mana.canPlay());
        assertFalse(vivi.isTapped());
        assertTrue(island.isTapped());
        assertEquals(p.getManaPool().totalMana(), 0);
        assertFalse(canPay(p, "Opt"), "Vivi is spent and the Island is tapped");
    }

    @Test
    public void zeroPowerOrOffTurnLimitedManaDoesNotPay() {
        final Player p = sacrificeBoard(0, "Island");
        final Card vivi = addCard("Vivi Ornitier", p);
        assertFalse(canPay(p, "Divination"), "Vivi has no power");
        vivi.setCounters(CounterEnumType.P1P1, 2);
        p.getGame().getPhaseHandler().devModeSet(PhaseType.MAIN2, p.getGame().getPlayers().get(0));
        assertFalse(canPay(p, "Counterspell"), "Vivi cannot activate on another player's turn");
    }

    @Test
    public void unlimitedZeroCostManaStaysOutOfPaymentPlanning() {
        final Player p = sacrificeBoard(0);
        final Card source = addCard("Grizzly Bears", p);
        source.addSpellAbility(AbilityFactory.getAbility("AB$ Mana | Cost$ 0 | Produced$ U", source));
        assertFalse(canPay(p, "Counterspell"));
    }

    private CardCollection sourcesToPay(final Player p, final String cost) {
        // applies the static abilities that grant the mana abilities
        p.getGame().getAction().checkStateEffects(true);
        final SpellAbility sa = addCardToZone("Grizzly Bears", p, ZoneType.Hand).getFirstSpellAbility();
        sa.setActivatingPlayer(p);
        return ComputerUtilMana.getManaSourcesToPayCost(new ManaCostBeingPaid(new ManaCost(new ManaCostParser(cost))), sa, p, false);
    }

    @Test
    public void grantedTwoManaAbilityOnLandPaysBothShards() {
        final Player p = sacrificeBoard(0, "Mountain", "Mountain");
        final Card forest = addCard("Forest", p);
        addCard("Gift of Paradise", p).attachToEntity(forest, null);
        assertEquals(sourcesToPay(p, "1 G"), new CardCollection(forest));
    }

    @Test
    public void grantedTwoManaAbilityOnTreasurePaysBothShards() {
        final Player p = sacrificeBoard(0, "Goldspan Dragon");
        final Card treasure = addToken("c_a_treasure_sac", p);
        assertEquals(sourcesToPay(p, "1 R"), new CardCollection(treasure));
    }

    @Test
    public void landIsNotSacrificedForMoreManaThanNeeded() {
        // Crystal Vein's sacrifice ability makes {C}{C}, but {1} only needs the tap ability
        final Player p = sacrificeBoard(0, "Crystal Vein");
        final SpellAbility sa = addCardToZone("Grizzly Bears", p, ZoneType.Hand).getFirstSpellAbility();
        sa.setActivatingPlayer(p);
        assertTrue(ComputerUtilMana.payManaCost(new ManaCostBeingPaid(new ManaCost(new ManaCostParser("1"))), sa, p, false));
        assertEquals(p.getCardsIn(ZoneType.Battlefield).size(), 1, "Crystal Vein should still be on the battlefield");
    }

    @Test
    public void humanScannedByAiCountsSacrificeMana() {
        final Player p = sacrificeBoard(2, "Phyrexian Altar", "Blood Pet");
        p.dangerouslySetController(new PlayerControllerForTests(p.getGame(), p, p.getLobbyPlayer()));
        assertFalse(canPay(p, "Hill Giant"), "without an AI controller the Altar is used once");

        // the available actions scan runs a human's payment under a temporary AI controller
        p.runWithController(() -> {
            assertFalse(p.isAI());
            assertTrue(canPay(p, "Centaur Courser"), "{2}{G} from two tokens and Blood Pet");
            assertFalse(canPay(p, "Hill Giant"), "{3}{R} would count Blood Pet twice");
        }, new PlayerControllerAi(p.getGame(), p, p.getLobbyPlayer()));
    }

    @Test
    public void humanScannedByAiCountsLotusForACheapSpell() {
        final Player p = sacrificeBoard(0, "Lotus Bloom");
        assertFalse(canPay(p, "Savannah Lions"), "the AI keeps a Lotus for a spell of mana value 4 or more");

        p.dangerouslySetController(new PlayerControllerForTests(p.getGame(), p, p.getLobbyPlayer()));
        p.runWithController(() -> assertTrue(canPay(p, "Savannah Lions")),
                new PlayerControllerAi(p.getGame(), p, p.getLobbyPlayer()));
    }

    @Test
    public void humanScannedByAiPaysChannelLifeAtLowLife() {
        final Player p = sacrificeBoard(0);
        p.setLife(5, null);
        final Card channelEffect = addCardToZone("Channel", p, ZoneType.Command);
        channelEffect.addSpellAbility(AbilityFactory.getAbility(channelEffect, "ABMana"));
        p.dangerouslySetController(new PlayerControllerForTests(p.getGame(), p, p.getLobbyPlayer()));
        p.runWithController(() -> assertTrue(canPay(p, "Sol Ring")),
                new PlayerControllerAi(p.getGame(), p, p.getLobbyPlayer()));
    }

    @Test
    public void humanScannedByAiCountsATreasureWhoseSacrificeIsPunished() {
        final Player p = sacrificeBoard(0);
        addToken("c_a_treasure_sac", p);
        addCard("Bloodroot Apothecary", p.getGame().getPlayers().get(0));
        assertFalse(canPay(p, "Savannah Lions"), "the AI won't take two poison counters for a Treasure");

        p.dangerouslySetController(new PlayerControllerForTests(p.getGame(), p, p.getLobbyPlayer()));
        p.runWithController(() -> assertTrue(canPay(p, "Savannah Lions")),
                new PlayerControllerAi(p.getGame(), p, p.getLobbyPlayer()));
    }

    @Test
    public void batteryRemovesOnlyTheCountersItNeeds() {
        final Player p = initAndCreateGame().getPlayers().get(1);
        final Card battery = addCard("Blue Mana Battery", p);
        battery.setCounters(CounterEnumType.CHARGE, 5);

        payForReal(p, "2 U U");
        assertEquals(battery.getCounters(CounterEnumType.CHARGE), 2, "its first {U} needs no counter");
    }

    @Test
    public void batteryKeepsItsCountersWhenLandsCanPay() {
        final Player p = initAndCreateGame().getPlayers().get(1);
        addCards("Swamp", 3, p);
        final Card battery = addCard("Blue Mana Battery", p);
        battery.setCounters(CounterEnumType.CHARGE, 5);

        payForReal(p, "3 U");
        assertEquals(battery.getCounters(CounterEnumType.CHARGE), 5);
    }

    @Test
    public void batteryAddsCountersForWhatTheLandsCannotPay() {
        final Player p = initAndCreateGame().getPlayers().get(1);
        addCard("Swamp", p);
        final Card battery = addCard("Blue Mana Battery", p);
        battery.setCounters(CounterEnumType.CHARGE, 5);

        payForReal(p, "3 U");
        assertEquals(battery.getCounters(CounterEnumType.CHARGE), 3);
        assertTrue(AiCardMemory.getMemorySet(p, AiCardMemory.MemorySetMana.UNPAID_COSTS).isEmpty(),
                "trials with too few counters are not unpaid costs");
    }

    @Test
    public void testPaymentCountsBatteryCounters() {
        final Player p = initAndCreateGame().getPlayers().get(1);
        addCard("Island", p);
        addCard("Blue Mana Battery", p).setCounters(CounterEnumType.CHARGE, 3);
        assertTrue(canPay(p, "Air Elemental"), "{3}{U}{U}: the Island and the Battery's free {U} pay two, its counters the rest");
    }

    @Test
    public void twoCounterSourcesRemoveOnlyWhatTheCostNeeds() {
        final Player p = initAndCreateGame().getPlayers().get(1);
        addCards("Wastes", 2, p);
        final Card battery = addCard("Black Mana Battery", p);
        battery.setCounters(CounterEnumType.CHARGE, 5);
        final Card silos = addCard("Sand Silos", p);
        silos.setCounters(CounterEnumType.STORAGE, 5);

        payForReal(p, "2 U U B");
        assertEquals(battery.getCounters(CounterEnumType.CHARGE), 5, "Silos makes {U}{U}, the Battery its free {B}, the Wastes {2}");
        assertEquals(silos.getCounters(CounterEnumType.STORAGE), 3);
    }

    @Test
    public void signetIsPaidByACounterSourceThatAlsoPaysAColor() {
        final Player p = initAndCreateGame().getPlayers().get(1);
        addCard("Plains", p);
        addCard("Azorius Signet", p);
        final Card battery = addCard("Blue Mana Battery", p);
        battery.setCounters(CounterEnumType.CHARGE, 3);

        payForReal(p, "W W U U");
        assertEquals(battery.getCounters(CounterEnumType.CHARGE), 2);
    }

    @Test
    public void haruspexDoesNotRemoveTheCountersKeepingItAlive() {
        final Player p = sacrificeBoard(0, "Forest");
        final Card haruspex = addCard("Haruspex", p); // 2/2
        haruspex.setSickness(false);
        haruspex.setCounters(CounterEnumType.P1P1, 2);
        haruspex.setDamage(3);
        assertFalse(canPay(p, "Grizzly Bears"));
    }

    @Test
    public void haruspexWithUndyingMayRemoveItsLastCounters() {
        final Player p = sacrificeBoard(0, "Forest");
        final Card haruspex = addCard("Haruspex", p); // 2/2
        haruspex.setSickness(false);
        haruspex.setCounters(CounterEnumType.P1P1, 2);
        haruspex.setDamage(3);
        haruspex.addChangedCardKeywords(Lists.newArrayList("Undying"), null, false, p.getGame().getNextTimestamp(), null);
        assertTrue(canPay(p, "Grizzly Bears"));
    }

    @Test
    public void batteryPayingASignetsCostAddsNoCounterForItsOwnMana() {
        final Player p = initAndCreateGame().getPlayers().get(1);
        final Card battery = addCard("Blue Mana Battery", p);
        battery.setCounters(CounterEnumType.CHARGE, 3);
        final SpellAbility signet = addCard("Azorius Signet", p).getManaAbilities().get(0);
        signet.setActivatingPlayer(p);

        // a mana ability's own cost is paid without caps on X
        final ManaCostBeingPaid cost = new ManaCostBeingPaid(new ManaCost(new ManaCostParser("1")));
        assertTrue(ComputerUtilMana.payManaCost(cost, signet, p, false) && cost.isPaid());
        assertEquals(battery.getCounters(CounterEnumType.CHARGE), 3);
    }

    @Test
    public void testPaymentWithAStorageLandLeavesNoXBehind() {
        final Player p = initAndCreateGame().getPlayers().get(1);
        final Card vault = addCard("Bottomless Vault", p);
        vault.setCounters(CounterEnumType.STORAGE, 4);

        assertTrue(canPay(p, "Gravedigger")); // {3}{B}
        assertNull(vault.getManaAbilities().get(0).getXManaCostPaid());
    }

    @Test
    public void snowStorageLandStillMakesManaForASnowShard() {
        final Player p = initAndCreateGame().getPlayers().get(1);
        final Card vault = addCard("Bottomless Vault", p);
        vault.addType("Snow");
        vault.setCounters(CounterEnumType.STORAGE, 3);

        payForReal(p, "S");
        assertEquals(vault.getCounters(CounterEnumType.STORAGE), 2);
    }

    @Test
    public void manaEstimateCountsRemovableCounters() {
        final Player p = initAndCreateGame().getPlayers().get(1);
        addCard("Plains", p);
        addCard("Blue Mana Battery", p).setCounters(CounterEnumType.CHARGE, 3);
        addCard("Bottomless Vault", p).setCounters(CounterEnumType.STORAGE, 2);

        // Plains 1, Battery {U} plus one per counter, Vault one per counter
        assertEquals(ComputerUtilMana.getAvailableManaEstimate(p), 1 + 4 + 2);
    }

    @Test
    public void nykthosChoosesTheColorThePaymentNeeds() {
        final Player p = initAndCreateGame().getPlayers().get(1);
        addCards("Island", 2, p);
        addCard("Nykthos, Shrine to Nyx", p);
        addCard("Leatherback Baloth", p);
        // blue is the most prominent color, but green has as much devotion
        addCards("Merfolk of the Pearl Trident", 3, p);

        payForReal(p, "G G G");
    }

    @Test
    public void anyColorSourcePaysAHybridSymbolOutsideTheProminentColors() {
        final Player p = initAndCreateGame().getPlayers().get(1);
        p.getGame().getPhaseHandler().devModeSet(PhaseType.MAIN2, p);
        addCard("Gilded Lotus", p);
        // green is the most prominent color, and green pays no part of {R/W}
        addCards("Grizzly Bears", 2, p);
        addCardToZone("Llanowar Elves", p, ZoneType.Hand);

        assertTrue(canPay(p, "Boros Recruit"));
        payForReal(p, "R/W");
    }

    private Map<Card, ManaCostShard> convoke(final String cost, final Card... creatures) {
        // as CostAdjustment passes it: the cost being paid lists its symbols in colour order, white first
        final ManaCost toPay = new ManaCostBeingPaid(new ManaCost(new ManaCostParser(cost))).toManaCost();
        return ComputerUtilMana.getConvokeOrImproviseFromList(toPay, Lists.newArrayList(creatures), false, true);
    }

    @Test
    public void convokePaysEveryColoredSymbolTheCreaturesCan() {
        final Player p = initAndCreateGame().getPlayers().get(1);
        // {W} comes first and so does the green-white creature, but only it pays {G}: Savannah Lions takes {W}
        final Card pridemage = addCard("Qasali Pridemage", p);
        final Card lions = addCard("Savannah Lions", p);

        assertEquals(convoke("1 G W", pridemage, lions), Map.of(pridemage, ManaCostShard.GREEN, lions, ManaCostShard.WHITE));
    }

    @Test
    public void convokePaysHybridSymbols() {
        final Player p = initAndCreateGame().getPlayers().get(1);
        final List<Card> corpses = addCards("Walking Corpse", 3, p);

        final Map<Card, ManaCostShard> chosen = convoke("1 B/G B/G", corpses.toArray(new Card[0]));
        assertEquals(chosen.size(), 3);
        assertEquals(chosen.values().stream().filter(s -> s == ManaCostShard.BG).count(), 2L);
    }

    @Test
    public void failedTestPaymentClearsTheColorPickedForNykthos() {
        final Player p = initAndCreateGame().getPlayers().get(1);
        addCard("Plains", p);
        addCard("Azorius Signet", p);
        final Card nykthos = addCard("Nykthos, Shrine to Nyx", p);
        addCard("White Knight", p);
        addCards("Merfolk of the Pearl Trident", 3, p);

        final SpellAbility sa = addCardToZone("Grizzly Bears", p, ZoneType.Hand).getFirstSpellAbility();
        sa.setActivatingPlayer(p);
        assertNull(ComputerUtilMana.getManaSourcesToPayCost(new ManaCostBeingPaid(new ManaCost(new ManaCostParser("W W W W"))), sa, p, false));

        final SpellAbility devotion = nykthos.getManaAbilities().stream().filter(ma -> ma.getApi() == ApiType.ChooseColor).findFirst().orElseThrow();
        assertEquals(devotion.getSubAbility().getManaPart().getExpressChoice(), "", "a color left behind would steer Nykthos's next activation");
    }

    @Test
    public void testPaymentCountsDevotionMana() {
        final Player p = initAndCreateGame().getPlayers().get(1);
        addCard("Nyx Lotus", p);
        addCard("Leatherback Baloth", p);
        assertTrue(canPay(p, "Leatherback Baloth"), "{G}{G}{G}: Nyx Lotus adds one {G} for each of the Baloth's");
    }

    @Test
    public void chosenPlayerManaGoesToTheAi() {
        final Player p = initAndCreateGame().getPlayers().get(1);
        addCard("Victory Chimes", p);
        payForReal(p, "1");
    }

    @Test
    public void chosenPlayerChoosesTheColorThePaymentNeeds() {
        final Player p = initAndCreateGame().getPlayers().get(1);
        addCard("Spectral Searchlight", p);
        payForReal(p, "U");
    }

    @Test
    public void chosenPlayerManaPaysWithASacrificeCost() {
        final Game game = initAndCreateGame();
        final Player p = game.getPlayers().get(1);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN2, p);
        addCard("Valleymaker", p).setSickness(false);
        addCard("Forest", p);
        payForReal(p, "G G G");
    }

    @Test
    public void colorChoosingFilterFixesColor() {
        final Player p = initAndCreateGame().getPlayers().get(1);
        addCard("Forest", p);
        addCard("Foraging Wickermaw", p);
        payForReal(p, "U");
    }

    /**
     * The estimate and the payment have to agree. Lion's Eye Diamond is left out on purpose: the payer never takes it for
     * a spell (it is an instant-speed ability that discards the hand, and the loops crack it by themselves), so the
     * estimate says no and the payment says no.
     */
    private void estimateAndPaymentAgree(final Player p, final String spell) {
        final SpellAbility sa = addCardToZone(spell, p, ZoneType.Hand).getFirstSpellAbility();
        sa.setActivatingPlayer(p);
        assertTrue(ComputerUtilMana.canPayManaCost(sa, p, 0, false), "the estimate for " + spell);
        assertTrue(ComputerUtilMana.payManaCost(sa.getPayCosts(), p, sa, false), "the payment of " + spell);
    }

    @Test
    public void lotusPetalPaysForBrainstorm() {
        final Player p = sacrificeBoard(0, "Lotus Petal");
        estimateAndPaymentAgree(p, "Brainstorm");
    }

    @Test
    public void lionsEyeDiamondIsNotAnAutomaticSourceForASpell() {
        final Player p = sacrificeBoard(0, "Lion's Eye Diamond");
        final SpellAbility sa = addCardToZone("Burning Wish", p, ZoneType.Hand).getFirstSpellAbility();
        sa.setActivatingPlayer(p);
        assertFalse(ComputerUtilMana.canPayManaCost(sa, p, 0, false), "the estimate must not count the Diamond");
        assertFalse(ComputerUtilMana.payManaCost(sa.getPayCosts(), p, sa, false), "and the payer must not take it");
    }

    @Test
    public void phyrexianLifePaymentRespectsKarnsSylex() {
        final Player p = sacrificeBoard(0, "Karn's Sylex");
        p.setLife(14, null);
        final SpellAbility sa = addCardToZone("Phyrexian Metamorph", p, ZoneType.Hand).getFirstSpellAbility();
        assertFalse(ComputerUtilMana.canPayLifeForManaShard(p, sa, 2));
    }

    @Test
    public void phyrexianLifePaymentHonorsNeverPolicy() {
        final Player p = sacrificeBoard(0);
        final SpellAbility sa = addCardToZone("Mental Misstep", p, ZoneType.Hand).getFirstSpellAbility();
        assertFalse(ComputerUtilMana.canPayLifeForManaShard(p, sa, 2));
    }

    @Test
    public void phyrexianLifePaymentHonorsOnFatalDamagePolicy() {
        final Player p = sacrificeBoard(0);
        final SpellAbility sa = addCardToZone("Gut Shot", p, ZoneType.Hand).getFirstSpellAbility();
        assertFalse(ComputerUtilMana.canPayLifeForManaShard(p, sa, 2));
        p.getGame().getPlayers().get(0).setLife(1, null);
        assertTrue(ComputerUtilMana.canPayLifeForManaShard(p, sa, 2));
    }

    /** A player in their own main phase. */
    private Player auraBoard() {
        final Game game = initAndCreateGame();
        final Player p = game.getPlayers().get(1);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, p);
        return p;
    }

    private Card enchant(final Player p, final String aura, final Card land) {
        final Card c = addCard(aura, p);
        c.attachToEntity(land, null);
        p.getGame().getAction().checkStateEffects(true);
        return c;
    }

    @Test
    public void auraChosenColorPaysAShard() {
        final Player p = auraBoard();
        final Card forest = addCard("Forest", p);
        enchant(p, "Utopia Sprawl", forest).setChosenColors(Lists.newArrayList("blue"));
        assertTrue(canPay(p, "Coral Merfolk"));
        payForReal(p, "1 U");
        assertTrue(forest.isTapped());
    }

    @Test
    public void auraAnyColorIgnoresMostCommonColorInHand() {
        final Player p = auraBoard();
        enchant(p, "Fertile Ground", addCard("Forest", p));
        addCard("Forest", p);
        for (int i = 0; i < 3; i++) {
            addCardToZone("Coral Merfolk", p, ZoneType.Hand);
        }
        assertTrue(canPay(p, "Goblin Piker"));
        payForReal(p, "1 R");
    }

    @Test
    public void auraAnyColorMakesThePlannedColor() {
        final Player p = auraBoard();
        enchant(p, "Fertile Ground", addCard("Forest", p));
        addCard("Plains", p);
        assertTrue(canPay(p, "Azorius First-Wing"));
        payForReal(p, "W U");
    }

    @Test
    public void auraColorsKeepThePlainsForWhite() {
        final Player p = auraBoard();
        enchant(p, "Utopia Sprawl", addCard("Forest", p)).setChosenColors(Lists.newArrayList("blue"));
        enchant(p, "Fertile Ground", addCard("Forest", p));
        addCard("Plains", p);
        // both Forests are needed for blue, so the Plains has to pay {W}
        payForReal(p, "W U U");
    }

    @Test
    public void auraAnyColorPaysTheShardItsLandLeaves() {
        final Player p = auraBoard();
        enchant(p, "Fertile Ground", addCard("Forest", p));
        addCard("Island", p);
        // the Forest pays {G}, so the extra mana has to be blue
        assertTrue(canPay(p, "Voidslime"));
        payForReal(p, "G U U");
    }

    @Test
    public void paymentPlanNamesEachActivationAndTheManaItMakes() {
        Game game = initAndCreateGame();
        final Player p = game.getPlayers().get(1);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN2, p);
        addCard("Forest", p);
        addCard("Gilded Lotus", p);
        final SpellAbility sa = addCardToZone("Grizzly Bears", p, ZoneType.Hand).getFirstSpellAbility();
        sa.setActivatingPlayer(p);

        final ManaCostBeingPaid cost = new ManaCostBeingPaid(new ManaCost(new ManaCostParser("3 U")));
        final List<ComputerUtilMana.PaymentStep> plan = ComputerUtilMana.getManaPaymentPlan(cost, sa, p, false);

        // the Lotus makes {U}{U}{U} and pays the {U} and two of the generic; the Forest pays the rest
        assertEquals(plan.size(), 2, "plan " + plan);
        final ComputerUtilMana.PaymentStep lotus = plan.stream().filter(s -> s.ability().getHostCard().getName().equals("Gilded Lotus")).findFirst().orElseThrow();
        assertEquals(lotus.produced(), "U U U");
        assertEquals(new CardCollection(plan.stream().map(s -> s.ability().getHostCard()).collect(Collectors.toList())),
                ComputerUtilMana.getManaSourcesToPayCost(new ManaCostBeingPaid(cost), sa, p, false));
        assertEquals(cost.getConvertedManaCost(), 4, "the plan leaves the cost unpaid");
        assertNull(ComputerUtilMana.getManaPaymentPlan(new ManaCostBeingPaid(new ManaCost(new ManaCostParser("5 U"))), sa, p, false));
    }

    private Player phyrexianBoard(final boolean human, final String... lands) {
        final Player p = sacrificeBoard(0, lands);
        if (human) {
            p.dangerouslySetController(new PlayerControllerForTests(p.getGame(), p, p.getLobbyPlayer()));
        }
        return p;
    }

    /** Pays the spell's mana cost for real and returns the life the payer is left with. */
    private int payPhyrexianForReal(final Player p, final String spell) {
        final SpellAbility sa = addCardToZone(spell, p, ZoneType.Hand).getFirstSpellAbility();
        sa.setActivatingPlayer(p);
        assertTrue(ComputerUtilMana.payManaCost(sa.getPayCosts(), p, sa, false));
        return p.getLife();
    }

    @Test
    public void humanPaysAPhyrexianSymbolTheCardsAiPolicyRefusesWithLife() {
        // Gitaxian Probe {U/P}: AIPhyrexianPayment$ Never; Gut Shot {R/P}: only to finish a player at 1 life
        assertTrue(canPay(phyrexianBoard(true, "Swamp"), "Gitaxian Probe"));
        assertTrue(canPay(phyrexianBoard(true), "Gut Shot"));
        assertEquals(payPhyrexianForReal(phyrexianBoard(true, "Swamp"), "Gitaxian Probe"), 18);
    }

    @Test
    public void aiKeepsTheCardsPhyrexianPolicy() {
        assertFalse(canPay(phyrexianBoard(false, "Swamp"), "Gitaxian Probe"));
        assertFalse(canPay(phyrexianBoard(false), "Gut Shot"));
    }

    @Test
    public void phyrexianSymbolsArePaidWithLifeWhenTheirManaIsNeededForTheRest() {
        // Dismember {1}{B/P}{B/P}: two Swamps pay {1} and one symbol, 2 life the other
        for (final boolean human : new boolean[] {true, false}) {
            assertTrue(canPay(phyrexianBoard(human, "Swamp", "Swamp"), "Dismember"));
            assertEquals(payPhyrexianForReal(phyrexianBoard(human, "Swamp", "Swamp"), "Dismember"), 18);
            assertEquals(payPhyrexianForReal(phyrexianBoard(human, "Swamp"), "Dismember"), 16);
            assertEquals(payPhyrexianForReal(phyrexianBoard(human, "Swamp", "Swamp", "Swamp"), "Dismember"), 20);
        }
        // the plan names the sources that payment taps, leaving a symbol to life
        final Player planner = phyrexianBoard(true, "Swamp", "Swamp");
        final SpellAbility dismember = addCardToZone("Dismember", planner, ZoneType.Hand).getFirstSpellAbility();
        dismember.setActivatingPlayer(planner);
        assertEquals(ComputerUtilMana.getManaPaymentPlan(new ManaCostBeingPaid(dismember.getPayCosts().getTotalMana()), dismember, planner, false).size(), 2);
        // Birthing Pod {3}{G/P}
        assertEquals(payPhyrexianForReal(phyrexianBoard(true, "Forest", "Forest", "Forest"), "Birthing Pod"), 18);
        assertFalse(canPay(phyrexianBoard(true, "Forest", "Forest"), "Birthing Pod"));
    }

    /** Pays {@code manaCost} for real for a vanilla spell and returns whether it was paid; the cost may be mana-only. */
    private boolean payCost(final Player p, final String manaCost, final boolean manaOnly) {
        final SpellAbility sa = addCardToZone("Grizzly Bears", p, ZoneType.Hand).getFirstSpellAbility();
        sa.setActivatingPlayer(p);
        final ManaCostBeingPaid cost = new ManaCostBeingPaid(new ManaCost(new ManaCostParser(manaCost)));
        cost.setPayWithManaOnly(manaOnly);
        return ComputerUtilMana.payManaCost(cost, sa, p, false) && cost.isPaid();
    }

    /** A payer that taps every untapped candidate for Convoke or Improvise, mana creatures and mana rocks included. */
    private Player convokesEverything(final String... permanents) {
        final Player p = sacrificeBoard(0, permanents);
        p.dangerouslySetController(new PlayerControllerForTests(p.getGame(), p, p.getLobbyPlayer()) {
            @Override
            public Map<Card, ManaCostShard> chooseCardsForConvokeOrImprovise(final SpellAbility sa, final ManaCost manaCost,
                    final CardCollectionView untappedCards, final boolean artifacts, final boolean creatures, final Integer maxReduction) {
                return ComputerUtilMana.getConvokeOrImproviseFromList(manaCost, new ArrayList<>(untappedCards), artifacts, creatures);
            }
        });
        for (final Card c : p.getCardsIn(ZoneType.Battlefield)) {
            c.setSickness(false);
        }
        return p;
    }

    @Test
    public void aCreatureTappedForConvokeDoesNotAlsoPayWithItsMana() {
        // the Elves convoke {1} of Venerated Loxodon's {4}{W}; three Plains leave {1}, which the tapped Elves can't pay
        assertFalse(canPay(convokesEverything("Llanowar Elves", "Plains", "Plains", "Plains"), "Venerated Loxodon"));
        assertTrue(canPay(convokesEverything("Llanowar Elves", "Plains", "Plains", "Plains", "Plains"), "Venerated Loxodon"));
    }

    @Test
    public void anArtifactTappedForImproviseDoesNotAlsoPayWithItsMana() {
        // Mind Stone improvises {1} of Reverse Engineer's {3}{U}{U}; three Islands leave {1}
        assertFalse(canPay(convokesEverything("Mind Stone", "Island", "Island", "Island"), "Reverse Engineer"));
        assertTrue(canPay(convokesEverything("Mind Stone", "Island", "Island", "Island", "Island"), "Reverse Engineer"));
    }

    private Player krrikBoard(final String... lands) {
        final Player p = phyrexianBoard(true, lands);
        addCard("K'rrik, Son of Yawgmoth", p);
        p.getGame().getAction().checkStaticAbilities();
        assertTrue(p.hasKeyword("PayLifeInsteadOf:B"));
        return p;
    }

    @Test
    public void aManaOnlyCostPaysBlackUnderKrrikWithManaOrNotAtAll() {
        final Player paid = krrikBoard("Swamp");
        assertTrue(payCost(paid, "B", true));
        assertEquals(paid.getLife(), 20);
        final Player shortOfMana = krrikBoard("Swamp");
        assertFalse(payCost(shortOfMana, "1 B", true));
        assertEquals(shortOfMana.getLife(), 20);
        // new with payLifeWhereManaFallsShort: unflagged, the {B} goes to life so the Swamp pays {1} (upstream fails)
        final Player unflagged = krrikBoard("Swamp");
        assertTrue(payCost(unflagged, "1 B", false));
        assertEquals(unflagged.getLife(), 18);
        // with no black source at all, the flagged {B} fails rather than taking life
        final Player noSource = krrikBoard();
        assertFalse(payCost(noSource, "B", true));
        assertEquals(noSource.getLife(), 20);
        final Player noSourceUnflagged = krrikBoard();
        assertTrue(payCost(noSourceUnflagged, "B", false));
        assertEquals(noSourceUnflagged.getLife(), 18);
    }

    @Test
    public void aHybridBlackSymbolIsPaidWithLifeUnderKrrik() {
        // {W/B} has a black component, so PayLifeInsteadOf:B lets 2 life pay it and the Plains pays {1};
        // mana-first, the Plains goes on {W/B} and leaves {1} unpaid
        final Player p = krrikBoard("Plains");
        assertTrue(payCost(p, "1 W/B", false));
        assertEquals(p.getLife(), 18);
    }

    @Test
    public void aManaOnlyCostPaysNoPhyrexianSymbolWithLife() {
        final Player p = phyrexianBoard(true, "Swamp", "Swamp");
        assertFalse(payCost(p, "1 B/P B/P", true));
        assertEquals(p.getLife(), 20);
        assertTrue(payCost(phyrexianBoard(true, "Swamp", "Swamp"), "1 B/P B/P", false));
        // with no black source at all, the flagged symbol fails rather than taking life
        final Player noSource = phyrexianBoard(true);
        assertFalse(payCost(noSource, "B/P", true));
        assertEquals(noSource.getLife(), 20);
        final Player noSourceUnflagged = phyrexianBoard(true);
        assertTrue(payCost(noSourceUnflagged, "B/P", false));
        assertEquals(noSourceUnflagged.getLife(), 18);
    }

    private boolean canPayAtLife(final Player p, final int life, final String spell) {
        p.setLife(life, null);
        return canPay(p, spell);
    }

    @Test
    public void lifeForPhyrexianSymbolsIsCheckedInTotal() {
        // Dismember with one Mountain needs both {B/P} paid with life: 4 in all
        assertFalse(canPayAtLife(phyrexianBoard(false, "Mountain"), 4, "Dismember"));
        assertTrue(canPayAtLife(phyrexianBoard(false, "Mountain"), 5, "Dismember"));
        assertFalse(canPayAtLife(phyrexianBoard(true, "Mountain"), 3, "Dismember"));
        assertTrue(canPayAtLife(phyrexianBoard(true, "Mountain"), 4, "Dismember"));
    }

    @Test
    public void humanPaysPhyrexianLifeDownToZeroButTheAiDoesNot() {
        // CR 119.4: a player may pay life equal to their life total
        final Player human = phyrexianBoard(true);
        human.setLife(2, null);
        assertTrue(canPay(human, "Gut Shot"));
        assertEquals(payPhyrexianForReal(human, "Gut Shot"), 0);
        // Mutagenic Growth {G/P} has no AI policy and needs nothing but 2 life
        assertFalse(canPayAtLife(phyrexianBoard(false), 2, "Mutagenic Growth"));
        assertTrue(canPayAtLife(phyrexianBoard(false), 3, "Mutagenic Growth"));
    }

    /** The ability of {@code name} on {@code p}'s battlefield with this API, activated by {@code p}. */
    private SpellAbility ability(final Player p, final String name, final ApiType api) {
        final Card c = p.getCardsIn(ZoneType.Battlefield).stream().filter(card -> card.getName().equals(name)).findFirst().orElseThrow();
        final SpellAbility sa = c.getSpellAbilities().stream().filter(a -> a.getApi() == api).findFirst().orElseThrow();
        sa.setActivatingPlayer(p);
        return sa;
    }

    @Test
    public void playerPaysAnAbilityWithTheCardsOwnMana() {
        // Cactus Preserve's {3} animation has no {T}, so the Preserve taps for one of the three
        final Player p = phyrexianBoard(true, "Cactus Preserve", "Forest", "Forest");
        final SpellAbility animate = ability(p, "Cactus Preserve", ApiType.Animate);
        assertTrue(ComputerUtilMana.canPayManaCost(animate, p, 0, false));
        assertTrue(ComputerUtilMana.payManaCost(animate.getPayCosts(), p, animate, false));
        assertTrue(p.getCardsIn(ZoneType.Battlefield).stream().allMatch(Card::isTapped));
        // the AI does not animate a land by tapping it
        final Player ai = phyrexianBoard(false, "Cactus Preserve", "Forest", "Forest");
        assertFalse(ComputerUtilMana.canPayManaCost(ability(ai, "Cactus Preserve", ApiType.Animate), ai, 0, false));
    }

    @Test
    public void cardNeverPaysAnAbilityThatTapsItWithItsOwnMana() {
        // Kher Keep's {1}{R}, {T}: its {T}: Add {C} can't pay for it
        for (final boolean human : new boolean[] {true, false}) {
            final Player p = phyrexianBoard(human, "Kher Keep", "Mountain");
            assertFalse(ComputerUtilMana.canPayManaCost(ability(p, "Kher Keep", ApiType.Token), p, 0, false));
            final Player two = phyrexianBoard(human, "Kher Keep", "Mountain", "Mountain");
            assertTrue(ComputerUtilMana.canPayManaCost(ability(two, "Kher Keep", ApiType.Token), two, 0, false));
        }
    }

    @Test
    public void cardNeverPaysAnAbilityWithManaThatRemovesIt() {
        // Tinder Wall's {R}, Sacrifice: sacrificing the Wall for {R}{R} would leave nothing to sacrifice
        final Player p = phyrexianBoard(true, "Tinder Wall");
        assertFalse(ComputerUtilMana.canPayManaCost(ability(p, "Tinder Wall", ApiType.DealDamage), p, 0, false));
        final Player mountain = phyrexianBoard(true, "Tinder Wall", "Mountain");
        assertTrue(ComputerUtilMana.canPayManaCost(ability(mountain, "Tinder Wall", ApiType.DealDamage), mountain, 0, false));
    }

    @Test
    public void playerPaysWithASourceWhoseRiderTheAiDeclines() {
        // Astrolabe ({1}, {T}, Sacrifice: Add two mana of any one color, draw a card next upkeep) funded by a Forest
        // pays {1}{G}. The AI weighs the delayed draw and declines it with an empty library; a player's payment does not.
        final Player p = phyrexianBoard(true, "Astrolabe", "Forest");
        assertTrue(canPay(p, "Grizzly Bears"));
        assertEquals(payPhyrexianForReal(p, "Grizzly Bears"), 20);
        assertTrue(p.getCardsIn(ZoneType.Graveyard).stream().anyMatch(c -> c.getName().equals("Astrolabe")));
        assertFalse(canPay(phyrexianBoard(false, "Astrolabe", "Forest"), "Grizzly Bears"));
    }

    /** Adds this many mana of one type to the player's pool, made by a card outside the battlefield. */
    private void floatMana(final Player p, final byte atom, final int amount) {
        final Card source = addCardToZone("Wastes", p, ZoneType.Exile);
        for (int i = 0; i < amount; i++) {
            p.getManaPool().addMana(new Mana(atom, source, null, p));
        }
    }

    private SpellAbility vanilla(final Player p) {
        final SpellAbility sa = addCardToZone("Grizzly Bears", p, ZoneType.Hand).getFirstSpellAbility();
        sa.setActivatingPlayer(p);
        return sa;
    }

    private static ManaCostBeingPaid cost(final String manaCost) {
        return new ManaCostBeingPaid(new ManaCost(new ManaCostParser(manaCost)));
    }

    @Test
    public void aFilterIsActivatedFirstWhenTheFreeModesLackItsColor() {
        // Swamp, Graven Cairns and Wastes have three free mana for {1}{B}{B} but one {B}: the Swamp must fund the Cairns
        for (final boolean human : new boolean[] {true, false}) {
            estimateAndPaymentAgree(phyrexianBoard(human, "Swamp", "Graven Cairns", "Wastes"), "Hypnotic Specter");
        }
    }

    @Test
    public void floatingManaIsNotHeldForASourceThatCannotPayTheSpell() {
        // Cormela's mana is for instants and sorceries, so the floating {C} pays Grizzly Bears' {1}
        for (final boolean human : new boolean[] {true, false}) {
            final Player p = phyrexianBoard(human, "Forest", "Cormela, Glamour Thief");
            floatMana(p, (byte) ManaAtom.COLORLESS, 1);
            estimateAndPaymentAgree(p, "Grizzly Bears");
        }
    }

    @Test
    public void restrictedManaDoesNotFundAnotherSource() {
        // Cormela's {U}{B}{R} can't pay Selesnya Signet's {1}: the estimate must not plan Wastes, Cormela, Signet
        for (final boolean human : new boolean[] {true, false}) {
            final boolean estimate = canPay(phyrexianBoard(human, "Cormela, Glamour Thief", "Selesnya Signet", "Wastes"), "Abrupt Decay");
            final Player p = phyrexianBoard(human, "Cormela, Glamour Thief", "Selesnya Signet", "Wastes");
            final SpellAbility sa = addCardToZone("Abrupt Decay", p, ZoneType.Hand).getFirstSpellAbility();
            sa.setActivatingPlayer(p);
            assertEquals(estimate, ComputerUtilMana.payManaCost(sa.getPayCosts(), p, sa, false));
        }
    }

    @Test
    public void aSacrificeLeavesTheVictimThatIsAlsoAManaSource() {
        // Phyrexian Tower sacrifices the token for {B}{B} and Generator Servant sacrifices itself for {C}{C}
        for (final boolean human : new boolean[] {true, false}) {
            final Player p = sacrificeBoard(1, "Phyrexian Tower", "Generator Servant");
            p.getCardsIn(ZoneType.Battlefield).forEach(c -> c.setSickness(false));
            if (human) {
                p.dangerouslySetController(new PlayerControllerForTests(p.getGame(), p, p.getLobbyPlayer()));
            }
            assertTrue(ComputerUtilMana.canPayManaCost(cost("B B C"), vanilla(p), p, false));
        }
    }

    @Test
    public void thePaymentSacrificesTheVictimThePlanChose() {
        // Auto payment: the plan gives Hill Giant to Phyrexian Tower and keeps Generator Servant for {C}{C}, and so
        // must the payment
        final Player p = sacrificeBoard(0, "Phyrexian Tower", "Generator Servant", "Hill Giant");
        p.getCardsIn(ZoneType.Battlefield).forEach(c -> c.setSickness(false));
        p.dangerouslySetController(new PlayerControllerForTests(p.getGame(), p, p.getLobbyPlayer()));
        final SpellAbility sa = vanilla(p);
        p.runWithController(() -> {
            assertTrue(ComputerUtilMana.canPayManaCost(cost("B B C"), sa, p, false));
            final ManaCostBeingPaid bbc = cost("B B C");
            assertTrue(ComputerUtilMana.payManaCost(bbc, sa, p, false) && bbc.isPaid());
        }, new PlayerControllerAi(p.getGame(), p, p.getLobbyPlayer()));
        assertTrue(p.getCardsIn(ZoneType.Graveyard).anyMatch(c -> c.getName().equals("Hill Giant")));
    }

    @Test
    public void aSummoningSickManaCreatureIsNotKeptForItsMana() {
        // Llanowar Elves came in this turn, so its {T} can't pay: it is fodder like any 1/1, cheaper than Grizzly Bears
        final Player p = sacrificeBoard(0, "Phyrexian Tower", "Llanowar Elves", "Grizzly Bears");
        p.getCardsIn(ZoneType.Battlefield).forEach(c -> c.setSickness(c.getName().equals("Llanowar Elves")));
        p.dangerouslySetController(new PlayerControllerForTests(p.getGame(), p, p.getLobbyPlayer()));
        final SpellAbility sa = vanilla(p);
        p.runWithController(() -> {
            final ManaCostBeingPaid bb = cost("B B");
            assertTrue(ComputerUtilMana.payManaCost(bb, sa, p, false) && bb.isPaid());
        }, new PlayerControllerAi(p.getGame(), p, p.getLobbyPlayer()));
        assertTrue(p.getCardsIn(ZoneType.Graveyard).anyMatch(c -> c.getName().equals("Llanowar Elves")));
    }

    @Test
    public void aManaCreatureIsNotKeptWhenTheOutletPaysTheRest() {
        // Phyrexian Tower's {B}{B} pays all of {1}{B}: Llanowar Elves' mana is not needed, so it is given up before
        // Craterhoof Behemoth, in the plan and in the payment
        final Player p = sacrificeBoard(0, "Phyrexian Tower", "Llanowar Elves", "Craterhoof Behemoth");
        p.getCardsIn(ZoneType.Battlefield).forEach(c -> c.setSickness(false));
        p.dangerouslySetController(new PlayerControllerForTests(p.getGame(), p, p.getLobbyPlayer()));
        final SpellAbility sa = vanilla(p);
        p.runWithController(() -> {
            assertTrue(ComputerUtilMana.canPayManaCost(cost("1 B"), sa, p, false));
            final ManaCostBeingPaid oneB = cost("1 B");
            assertTrue(ComputerUtilMana.payManaCost(oneB, sa, p, false) && oneB.isPaid());
        }, new PlayerControllerAi(p.getGame(), p, p.getLobbyPlayer()));
        assertTrue(p.getCardsIn(ZoneType.Battlefield).anyMatch(c -> c.getName().equals("Craterhoof Behemoth")));
    }

    @Test
    public void thePlanKeepsAManaCreatureOnlyWhileItsManaIsNeeded() {
        // Phyrexian Tower's victim: Llanowar Elves when the Tower pays all of {1}{B}, Craterhoof Behemoth when {G} is
        // left for the Elves
        final Player p = sacrificeBoard(0, "Phyrexian Tower", "Llanowar Elves", "Craterhoof Behemoth");
        p.getCardsIn(ZoneType.Battlefield).forEach(c -> c.setSickness(false));
        final SpellAbility tower = p.getCardsIn(ZoneType.Battlefield).stream()
                .filter(c -> c.getName().equals("Phyrexian Tower")).findFirst().orElseThrow()
                .getManaAbilities().stream().filter(ManaSacrifice::isSacrificeMana).findFirst().orElseThrow();
        tower.setActivatingPlayer(p);
        for (final String[] paid : new String[][] {{"1 B", "Llanowar Elves"}, {"1 B G", "Craterhoof Behemoth"}}) {
            final CardCollection keep = ManaSacrifice.manaSourcesToKeep(p, tower,
                    ManaPaymentPlanning.needsManaAfter(cost(paid[0]), tower, p, ManaCostShard.BLACK));
            final CardCollection victims = ManaPaymentPlanning.planManaSacrifices(tower, p, new CardCollection(), false, keep);
            assertEquals(victims.get(0).getName(), paid[1], paid[0]);
        }
    }

    @Test
    public void theOutletIsKeptBeforeAManaSourceItStillNeeds() {
        // Krark-Clan Ironworks pays {3}{C} by sacrificing Seat of the Synod, then itself: it must not give itself up
        // first to keep Seat's {U}
        final Player p = sacrificeBoard(0, "Krark-Clan Ironworks", "Seat of the Synod");
        p.dangerouslySetController(new PlayerControllerForTests(p.getGame(), p, p.getLobbyPlayer()));
        final SpellAbility sa = vanilla(p);
        p.runWithController(() -> {
            assertTrue(ComputerUtilMana.canPayManaCost(cost("3 C"), sa, p, false));
            final ManaCostBeingPaid paid = cost("3 C");
            assertTrue(ComputerUtilMana.payManaCost(paid, sa, p, false) && paid.isPaid());
        }, new PlayerControllerAi(p.getGame(), p, p.getLobbyPlayer()));
    }

    @Test
    public void anAiPaysWithAnOutletThatSacrificesItselfLast() {
        // an AI casting Thought-Knot Seer with Krark-Clan Ironworks and Seat of the Synod: Seat taps for {U}, then
        // Ironworks sacrifices Seat and then itself
        final Player p = sacrificeBoard(0, "Krark-Clan Ironworks", "Seat of the Synod");
        final SpellAbility seer = addCardToZone("Thought-Knot Seer", p, ZoneType.Hand).getFirstSpellAbility();
        seer.setActivatingPlayer(p);
        final ManaCostBeingPaid paid = cost("3 C");
        assertTrue(ComputerUtilMana.payManaCost(paid, seer, p, false) && paid.isPaid());
    }

    @Test
    public void theWorthCheckJudgesTheVictimThePaymentTakes() {
        // {1}{B}{G} still needs the Elves' {G} after the Tower's {B}{B}, so the Tower would take Craterhoof Behemoth:
        // worth giving up Llanowar Elves for Serra Angel, but not Craterhoof
        final Player p = sacrificeBoard(0, "Phyrexian Tower", "Llanowar Elves", "Craterhoof Behemoth");
        p.getCardsIn(ZoneType.Battlefield).forEach(c -> c.setSickness(false));
        final SpellAbility angel = addCardToZone("Serra Angel", p, ZoneType.Hand).getFirstSpellAbility();
        angel.setActivatingPlayer(p);
        ComputerUtilMana.payManaCost(cost("1 B G"), angel, p, false);
        assertTrue(p.getCardsIn(ZoneType.Battlefield).anyMatch(c -> c.getName().equals("Craterhoof Behemoth")));
    }

    @Test
    public void floatingManaPaysWhenTheFilterItWasHeldForIsReserved() {
        // the AI keeps Izzet Signet for its next spell: the floating {R} and the Island pay {R}{U}
        final Player p = phyrexianBoard(false, "Island", "Izzet Signet");
        floatMana(p, (byte) ManaAtom.RED, 1);
        AiCardMemory.rememberCard(p, p.getCardsIn(ZoneType.Battlefield).stream()
                .filter(c -> c.getName().equals("Izzet Signet")).findFirst().orElseThrow(),
                AiCardMemory.MemorySet.HELD_MANA_SOURCES_FOR_NEXT_SPELL);
        final ManaCostBeingPaid ru = cost("R U");
        assertTrue(ComputerUtilMana.payManaCost(ru, vanilla(p), p, false) && ru.isPaid());
    }

    @Test
    public void aSourceThatCannotPayTheSpellDoesNotHoldBackAFilter() {
        // Ancient Ziggurat's mana is for creature spells: counted as a {B}, it kept the Swamp from funding the Cairns
        for (final boolean human : new boolean[] {true, false}) {
            estimateAndPaymentAgree(phyrexianBoard(human, "Swamp", "Graven Cairns", "Ancient Ziggurat"), "Sign in Blood");
        }
    }

    @Test
    public void floatingManaPaysBeforeASecondLandWhenARestrictedSourceIsInPlay() {
        // held back for Cormela, whose mana can't pay Grizzly Bears, the floating {C} was wasted
        for (final boolean human : new boolean[] {true, false}) {
            final Player p = phyrexianBoard(human, "Forest", "Forest", "Cormela, Glamour Thief");
            floatMana(p, (byte) ManaAtom.COLORLESS, 1);
            estimateAndPaymentAgree(p, "Grizzly Bears");
            assertEquals(CardLists.count(p.getCardsIn(ZoneType.Battlefield), c -> c.getName().equals("Forest") && c.isUntapped()), 1);
            assertEquals(p.getManaPool().totalMana(), 0);
        }
    }

    @Test
    public void aSacrificeIsNotRequiredWhileTapsPay() {
        for (final boolean human : new boolean[] {true, false}) {
            final Player vein = phyrexianBoard(human, "Crystal Vein", "Mountain");
            assertTrue(ComputerUtilMana.payManaCost(cost("2"), vanilla(vein), vein, false));
            assertEquals(vein.getCardsIn(ZoneType.Battlefield).size(), 2);

            final Player tower = phyrexianBoard(human, "Phyrexian Tower", "Mountain", "Grizzly Bears");
            assertTrue(ComputerUtilMana.payManaCost(cost("2"), vanilla(tower), tower, false));
            assertEquals(tower.getCardsIn(ZoneType.Battlefield).size(), 3);
        }
    }

    @Test
    public void aZeroCostManaAbilityKeepsAncientTombFromBeingRequired() {
        for (final boolean human : new boolean[] {true, false}) {
            final Player p = phyrexianBoard(human, "Ancient Tomb", "Vivi Ornitier");
            final Card vivi = CardLists.filter(p.getCardsIn(ZoneType.Battlefield), c -> c.getName().equals("Vivi Ornitier")).get(0);
            vivi.setCounters(CounterEnumType.P1P1, 2);
            final int life = p.getLife();
            assertTrue(ComputerUtilMana.payManaCost(cost("2"), vanilla(p), p, false));
            assertEquals(p.getLife(), life);
        }
    }
}
