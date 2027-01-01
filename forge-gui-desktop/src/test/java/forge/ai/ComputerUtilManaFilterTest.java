package forge.ai;

import forge.card.mana.ManaAtom;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.mana.Mana;
import forge.game.mana.ManaCostBeingPaid;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import org.testng.AssertJUnit;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Mana abilities that cost mana themselves ("{1}, {T}: Add {W}{U}" on the Signets, "{W/U}, {T}: Add {W}{W}, {W}{U},
 * or {U}{U}" on the Shadowmoor filter lands) used to be invisible to ComputerUtilMana, for the AI and for the human's auto-pay.
 */
public class ComputerUtilManaFilterTest extends AITest {

    @DataProvider
    public Object[][] sourcePairs() {
        return new Object[][] {
                {"Forest", "Mossfire Valley", "Hardy Outlander", "Hill Giant", true},
                {"Forest", "Mossfire Valley", "Grizzly Bears", "Hill Giant", false},
                {"Island", "Darkwater Catacombs", "Rona, Herald of Invasion", "Demon of Dark Schemes", true},
                {"Plains", "Skycloud Expanse", "Wall of Omens", "Air Elemental", false},
        };
    }

    @Test(dataProvider = "sourcePairs")
    public void aHeldColorDoesNotStrandAFilter(String basic, String filter, String name, String held, boolean commander) {
        for (boolean hasHeldSpell : List.of(true, false)) {
            for (int basicCount : List.of(1, 0, 2)) {
                Player ai = initAndCreateGame().getPlayers().get(1);
                List<Card> basics = addCards(basic, basicCount, ai);
                Card paidSource = addCard(filter, ai);
                if (hasHeldSpell) {
                    addCardToZone(held, ai, ZoneType.Hand);
                }
                Card card = addCardToZone(name, ai, commander ? ZoneType.Command : ZoneType.Hand);
                if (commander) {
                    card.setCommander(true);
                }
                SpellAbility spell = card.getFirstSpellAbility();
                spell.setActivatingPlayer(ai);
                ManaCostBeingPaid cost = new ManaCostBeingPaid(spell.getPayCosts().getTotalMana());
                String label = name + ", basics=" + basicCount + ", held spell=" + hasHeldSpell;

                boolean estimate = ComputerUtilMana.canPayManaCost(spell, ai, 0, false);
                List<ComputerUtilMana.PaymentStep> plan = ComputerUtilMana.getManaPaymentPlan(cost, spell, ai, false);
                AssertJUnit.assertEquals(label + " estimate", basicCount > 0, estimate);
                AssertJUnit.assertEquals(label + " has plan", estimate, plan != null);
                AssertJUnit.assertFalse(label + " changed the board", paidSource.isTapped() || basics.stream().anyMatch(Card::isTapped));
                AssertJUnit.assertEquals(label + " floated mana during a probe", 0, ai.getManaPool().totalMana());
                if (basicCount == 1) {
                    final ManaCostBeingPaid shortCost = new ManaCostBeingPaid(cost);
                    shortCost.increaseGenericMana(1);
                    AssertJUnit.assertFalse(label + " one mana short", ComputerUtilMana.canPayManaCost(shortCost, spell, ai, false));
                    AssertJUnit.assertNull(label + " one mana short has no plan", ComputerUtilMana.getManaPaymentPlan(shortCost, spell, ai, false));
                }
                boolean paid = ComputerUtilMana.payManaCost(cost, spell, ai, false);
                AssertJUnit.assertEquals(label + " real payment", estimate, paid && cost.isPaid());
                if (plan != null) {
                    List<Card> ordered = plan.stream().map(step -> step.ability().getHostCard()).collect(Collectors.toList());
                    AssertJUnit.assertEquals(label + " activations", 2, ordered.size());
                    AssertJUnit.assertTrue(label + " startup source first", basics.contains(ordered.get(0)));
                    if (hasHeldSpell || basicCount == 1) {
                        AssertJUnit.assertEquals(label + " preserve a color only when possible", basicCount == 2, !paidSource.isTapped());
                    }
                    AssertJUnit.assertEquals(label + " filter in plan and actual payment", paidSource.isTapped(), ordered.contains(paidSource));
                }
            }
        }
    }

    @Test
    public void aRequiredFilterStillLetsThePaymentSpareAHeldColor() {
        for (String held : List.of("Hill Giant", "Craw Wurm")) {
            Player ai = initAndCreateGame().getPlayers().get(1);
            Card coast = addCard("Yavimaya Coast", ai);
            Card mountain = addCard("Mountain", ai);
            Card filter = addCard("Skycloud Expanse", ai);
            addCardToZone(held, ai, ZoneType.Hand);
            SpellAbility spell = addCardToZone("Wall of Omens", ai, ZoneType.Hand).getFirstSpellAbility();
            spell.setActivatingPlayer(ai);
            ManaCostBeingPaid cost = new ManaCostBeingPaid(spell.getPayCosts().getTotalMana());
            Card startup = held.equals("Hill Giant") ? coast : mountain;

            List<ComputerUtilMana.PaymentStep> plan = ComputerUtilMana.getManaPaymentPlan(cost, spell, ai, false);
            AssertJUnit.assertNotNull(plan);
            AssertJUnit.assertEquals(List.of(startup, filter),
                    plan.stream().map(step -> step.ability().getHostCard()).collect(Collectors.toList()));
            AssertJUnit.assertTrue(ComputerUtilMana.payManaCost(cost, spell, ai, false));
            AssertJUnit.assertTrue(startup.isTapped() && filter.isTapped());
            AssertJUnit.assertFalse((startup == coast ? mountain : coast).isTapped());
        }
    }

    @Test
    public void availableFloatingManaCanMakeTheFilterUnnecessary() {
        Player ai = initAndCreateGame().getPlayers().get(1);
        Card plains = addCard("Plains", ai);
        plains.setTapped(true);
        ai.getManaPool().addMana(new Mana((byte) ManaAtom.WHITE, plains, null, ai));
        Card forest = addCard("Forest", ai);
        Card filter = addCard("Mossfire Valley", ai);
        addCardToZone("Hill Giant", ai, ZoneType.Hand);
        SpellAbility spell = addCardToZone("Wall of Omens", ai, ZoneType.Hand).getFirstSpellAbility();
        spell.setActivatingPlayer(ai);
        ManaCostBeingPaid cost = new ManaCostBeingPaid(spell.getPayCosts().getTotalMana());

        List<ComputerUtilMana.PaymentStep> plan = ComputerUtilMana.getManaPaymentPlan(cost, spell, ai, false);
        AssertJUnit.assertNotNull(plan);
        AssertJUnit.assertEquals(List.of(forest),
                plan.stream().map(step -> step.ability().getHostCard()).collect(Collectors.toList()));
        AssertJUnit.assertTrue(ComputerUtilMana.payManaCost(cost, spell, ai, false));
        AssertJUnit.assertTrue(forest.isTapped());
        AssertJUnit.assertFalse(filter.isTapped());
    }

    @Test
    public void sparingAColorCannotCostLifeToFundAFilter() {
        Player ai = initAndCreateGame().getPlayers().get(1);
        Card forest = addCard("Forest", ai);
        Card tomb = addCard("Ancient Tomb", ai);
        Card filter = addCard("Skycloud Expanse", ai);
        addCardToZone("Craw Wurm", ai, ZoneType.Hand);
        SpellAbility spell = addCardToZone("Wall of Omens", ai, ZoneType.Hand).getFirstSpellAbility();
        spell.setActivatingPlayer(ai);
        int life = ai.getLife();

        AssertJUnit.assertEquals(List.of(forest, filter), plannedCards(spell, ai));
        AssertJUnit.assertTrue(payForReal(spell.getHostCard(), ai));
        AssertJUnit.assertFalse(tomb.isTapped());
        AssertJUnit.assertEquals(life, ai.getLife());
    }

    @Test
    public void aFilterPlanLeavesRequiredManaForTheSpell() {
        for (boolean floated : List.of(false, true)) {
            Player ai = initAndCreateGame().getPlayers().get(1);
            Card island = addCard("Island", ai);
            Card plains = addCard("Plains", ai);
            Card filter = addCard("Mossfire Valley", ai);
            if (floated) {
                island.setTapped(true);
                ai.getManaPool().addMana(new Mana((byte) ManaAtom.BLUE, island, null, ai));
            }
            SpellAbility spell = addCardToZone("Savage Knuckleblade", ai, ZoneType.Hand).getFirstSpellAbility();
            spell.setActivatingPlayer(ai);
            List<Card> plan = plannedCards(spell, ai);
            AssertJUnit.assertTrue(plan.contains(plains) && plan.contains(filter));
            AssertJUnit.assertTrue("Plains must fund the filter, not Island", plan.indexOf(plains) < plan.indexOf(filter));
            AssertJUnit.assertTrue(payForReal(spell.getHostCard(), ai));
        }
    }

    @Test
    public void aFilterPlanKeepsManaThatAvoidsASpellDrawback() {
        Player ai = initAndCreateGame().getPlayers().get(1);
        Card plains = addCard("Plains", ai);
        Card forest = addCard("Forest", ai);
        Card filter = addCard("Darkwater Catacombs", ai);
        SpellAbility spell = addCardToZone("Court Hussar", ai, ZoneType.Hand).getFirstSpellAbility();
        spell.setActivatingPlayer(ai);
        List<Card> plan = plannedCards(spell, ai);
        AssertJUnit.assertTrue(plan.containsAll(List.of(plains, forest, filter)));
        AssertJUnit.assertTrue("Forest, not the required white, must fund Catacombs", plan.indexOf(forest) < plan.indexOf(filter));
        AssertJUnit.assertTrue(payForReal(spell.getHostCard(), ai));
        AssertJUnit.assertTrue(spell.getPayingMana().stream().anyMatch(mana -> mana.getColor() == ManaAtom.WHITE));
    }

    @Test
    public void aFilterPlanDoesNotReserveManaForSymbolsPaidWithLife() {
        for (String name : List.of("Dismember", "Vampire Nighthawk")) {
            Player ai = initAndCreateGame().getPlayers().get(1);
            Card island = addCard("Island", ai);
            Card filter = addCard("Darkwater Catacombs", ai);
            if (name.equals("Vampire Nighthawk")) {
                addCard("K'rrik, Son of Yawgmoth", ai);
                ai.getGame().getAction().checkStaticAbilities();
                AssertJUnit.assertTrue(ai.hasKeyword("PayLifeInsteadOf:B"));
            }
            SpellAbility spell = addCardToZone(name, ai, ZoneType.Hand).getFirstSpellAbility();
            spell.setActivatingPlayer(ai);
            int life = ai.getLife();

            AssertJUnit.assertEquals(List.of(island, filter), plannedCards(spell, ai));
            AssertJUnit.assertTrue(payForReal(spell.getHostCard(), ai));
            AssertJUnit.assertTrue(name + " also uses life", ai.getLife() < life);
        }
    }

    private static List<Card> plannedCards(SpellAbility spell, Player player) {
        ManaCostBeingPaid cost = new ManaCostBeingPaid(spell.getPayCosts().getTotalMana());
        List<ComputerUtilMana.PaymentStep> plan = ComputerUtilMana.getManaPaymentPlan(cost, spell, player, false);
        AssertJUnit.assertNotNull(plan);
        return plan.stream().map(step -> step.ability().getHostCard()).collect(Collectors.toList());
    }

    private boolean payForReal(Card card, Player ai) {
        SpellAbility sa = card.getFirstSpellAbility();
        sa.setActivatingPlayer(ai);
        AssertJUnit.assertTrue(ComputerUtilMana.canPayManaCost(sa, ai, 0, false));
        ManaCostBeingPaid cost = new ManaCostBeingPaid(sa.getPayCosts().getTotalMana());
        return ComputerUtilMana.payManaCost(cost, sa, ai, false) && cost.isPaid();
    }

    @Test
    public void filterCannotReserveTheOnlyManaOfAnUnproducedColor() {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);

        addCard("Caves of Koilos", ai);
        addCard("Underground River", ai);
        addCard("Sunken Ruins", ai);
        addCard("Swamp", ai);
        Card ox = addCardToZone("Pillarfield Ox", ai, ZoneType.Hand);

        AssertJUnit.assertTrue(payForReal(ox, ai));
    }

    @Test
    public void floatingRequiredColorIsNotReservedForAnUnrelatedFilter() {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);

        Card caves = addCard("Caves of Koilos", ai);
        caves.setTapped(true);
        ai.getManaPool().addMana(new Mana((byte) ManaAtom.WHITE, caves, null, ai));
        addCard("Underground River", ai);
        addCard("Sunken Ruins", ai);
        addCard("Swamp", ai);
        Card ox = addCardToZone("Pillarfield Ox", ai, ZoneType.Hand);

        AssertJUnit.assertTrue(payForReal(ox, ai));
    }

    @Test
    public void signetIsUsedWhenLandsAloneFallShort() {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);

        addCards("Plains", 2, ai);
        Card signet = addCard("Azorius Signet", ai);
        Card troops = addCardToZone("Standing Troops", ai, ZoneType.Hand); // {2}{W}

        AssertJUnit.assertTrue(payForReal(troops, ai));
        AssertJUnit.assertTrue(signet.isTapped());
    }

    @Test
    public void signetCostDoesNotTakeTheOnlySourceOfANeededColor() {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);

        addCard("Swamp", ai);
        addCards("Plains", 2, ai);
        addCard("Azorius Signet", ai);
        Card zur = addCardToZone("Zur the Enchanter", ai, ZoneType.Hand); // {1}{W}{U}{B}

        AssertJUnit.assertTrue("Swamp must pay {B}, a Plains must pay for the Signet", payForReal(zur, ai));
    }

    @Test
    public void signetCostDoesNotTakeTheOnlySourceOfATwoGenericHybridColor() {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);

        addCard("Orzhov Signet", ai);
        addCard("Swamp", ai);
        addCard("Plains", ai);
        Card mountain = addCard("Mountain", ai);
        addCard("Island", ai);
        Card javelin = addCardToZone("Flame Javelin", ai, ZoneType.Hand); // {2/R}{2/R}{2/R}

        // the Mountain's red pays a {2/R} for one mana; paying the Signet with it leaves the cost a mana short
        AssertJUnit.assertTrue(payForReal(javelin, ai));
        AssertJUnit.assertTrue(mountain.isTapped());
    }

    @Test
    public void signetCostLeavesTheTwoGenericHybridColorForTheSpell() {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);

        addCard("Orzhov Signet", ai);
        addCard("Swamp", ai);
        addCard("Plains", ai);
        addCard("Mountain", ai);
        addCard("Island", ai);
        Card procession = addCardToZone("Spectral Procession", ai, ZoneType.Hand); // {2/W}{2/W}{2/W}

        // the Plains and the Signet's white pay two {2/W}, two more mana the third, and one land the Signet: four taps
        AssertJUnit.assertTrue(payForReal(procession, ai));
        AssertJUnit.assertEquals(4, ai.getCardsIn(ZoneType.Battlefield).stream().filter(Card::isTapped).count());
    }

    @Test
    public void filterLandPaysForBothColors() {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);

        addCard("Plains", ai);
        Card expanse = addCard("Skycloud Expanse", ai);
        Card firstWing = addCardToZone("Azorius First-Wing", ai, ZoneType.Hand); // {W}{U}

        AssertJUnit.assertTrue(payForReal(firstWing, ai));
        AssertJUnit.assertTrue(expanse.isTapped());
    }

    @Test
    public void hybridFilterLandTurnsOneColorIntoTwoOfAnother() {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);

        addCard("Plains", ai);
        Card gate = addCard("Mystic Gate", ai); // {W/U}, {T}: Add {W}{W}, {W}{U}, or {U}{U}
        Card counterspell = addCardToZone("Counterspell", ai, ZoneType.Hand); // {U}{U}

        AssertJUnit.assertTrue(payForReal(counterspell, ai));
        AssertJUnit.assertTrue(gate.isTapped());
    }

    @Test
    public void filterLandIsUsedBeforeTheLandThatPaysForIt() {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);

        addCard("Plains", ai);
        addCard("Mystic Gate", ai);
        Card knight = addCardToZone("Silver Knight", ai, ZoneType.Hand); // {W}{W}

        AssertJUnit.assertTrue("the Plains pays for the Gate, not for a {W}", payForReal(knight, ai));
    }

    @Test
    public void hybridFilterLandCannotPayForItself() {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);

        Card gate = addCard("Mystic Gate", ai);
        Card counterspell = addCardToZone("Counterspell", ai, ZoneType.Hand);

        SpellAbility sa = counterspell.getFirstSpellAbility();
        sa.setActivatingPlayer(ai);
        AssertJUnit.assertFalse(ComputerUtilMana.canPayManaCost(sa, ai, 0, false));
        AssertJUnit.assertEquals("the color choice made while testing is undone", "",
                gate.getManaAbilities().get(1).getManaPart().getExpressChoice());
    }

    @Test
    public void reflectingSourcePaysForTheSignet() {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);
        Player opponent = game.getPlayers().get(0);

        addCard("Plains", opponent);
        addCard("Island", opponent);
        addCard("Exotic Orchard", ai);
        addCard("Azorius Signet", ai);
        Card firstWing = addCardToZone("Azorius First-Wing", ai, ZoneType.Hand); // {W}{U}

        AssertJUnit.assertTrue(payForReal(firstWing, ai));
    }

    @Test
    public void manaEstimateCountsAChoiceOfColorsOnce() {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);

        addCard("Plains", ai);
        addCard("Azorius Guildgate", ai); // Add {W} or {U}
        addCard("Mystic Gate", ai); // {W/U}, {T}: Add {W}{W}, {W}{U}, or {U}{U}
        addCard("Azorius Signet", ai); // {1}, {T}: Add {W}{U}
        addCard("Crystal Quarry", ai); // {T}: Add {C}, or {5}, {T}: Add {W}{U}{B}{R}{G}
        addCard("River of Tears", ai); // Add {U}, or {B} instead after a land drop
        ai.setLandsPlayedThisTurn(1);

        AssertJUnit.assertEquals("each of the six makes one mana more than it costs", 6,
                ComputerUtilMana.getAvailableManaEstimate(ai));
    }

    @Test
    public void firstLandForAOneDropIsNotAFilterLand() {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);

        addCardToZone("Mystic Gate", ai, ZoneType.Hand);
        Card plains = addCardToZone("Plains", ai, ZoneType.Hand);
        addCardToZone("Savannah Lions", ai, ZoneType.Hand); // {W}

        List<SpellAbility> play = ((PlayerControllerAi) ai.getController()).getAi().chooseSpellAbilityToPlay();
        AssertJUnit.assertEquals("the Gate alone can't make {W}", plains, play.get(0).getHostCard());
    }

    @Test
    public void barbedSextantPaysAColorTheLandsLack() {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);

        fillLibrary(ai, 10);
        addCard("Plains", ai);
        addCard("Barbed Sextant", ai); // {1}, {T}, Sacrifice: Add one mana of any color. Draw a card next upkeep
        Card flyingMen = addCardToZone("Flying Men", ai, ZoneType.Hand); // {U}

        AssertJUnit.assertTrue(payForReal(flyingMen, ai));
        AssertJUnit.assertEquals(1, countCardsWithName(game, "Barbed Sextant", ZoneType.Graveyard));
    }

    @Test
    public void paymentCheckWithChromaticStarChangesNothing() {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);

        fillLibrary(ai, 10);
        Card plains = addCard("Plains", ai);
        Card star = addCard("Chromatic Star", ai); // draws a card when it is put into a graveyard
        Card flyingMen = addCardToZone("Flying Men", ai, ZoneType.Hand);
        int handSize = ai.getCardsIn(ZoneType.Hand).size();

        SpellAbility sa = flyingMen.getFirstSpellAbility();
        sa.setActivatingPlayer(ai);
        AssertJUnit.assertTrue(ComputerUtilMana.canPayManaCost(sa, ai, 0, false));
        AssertJUnit.assertTrue(star.isInZone(ZoneType.Battlefield));
        AssertJUnit.assertFalse(star.isTapped() || plains.isTapped());
        AssertJUnit.assertEquals(handSize, ai.getCardsIn(ZoneType.Hand).size());
        AssertJUnit.assertEquals("", star.getManaAbilities().get(0).getManaPart().getExpressChoice());
    }

    @Test
    public void implementsOfSacrificeTurnsOneManaIntoTwoOfAColor() {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);

        addCard("Plains", ai);
        addCard("Implements of Sacrifice", ai); // {1}, {T}, Sacrifice: Add two mana of any one color
        Card counterspell = addCardToZone("Counterspell", ai, ZoneType.Hand); // {U}{U}

        AssertJUnit.assertTrue(payForReal(counterspell, ai));
        AssertJUnit.assertEquals(1, countCardsWithName(game, "Implements of Sacrifice", ZoneType.Graveyard));
    }

    @Test
    public void colorFixerStaysLastWhenTheLandIsTheOnlySourceOfAHeldColor() {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);

        addCard("Scoured Barrens", ai); // Add {W} or {B}
        addCard("Agent of Stromgald", ai).setSickness(false); // {R}: Add {B}
        addCardToZone("Savannah Lions", ai, ZoneType.Hand); // the Barrens is the only {W} source
        Card carnophage = addCardToZone("Carnophage", ai, ZoneType.Hand); // {B}

        SpellAbility sa = carnophage.getFirstSpellAbility();
        sa.setActivatingPlayer(ai);
        AssertJUnit.assertTrue("no source makes the Agent's {R}, so the Barrens pays", ComputerUtilMana.canPayManaCost(sa, ai, 0, false));
    }

    @Test
    public void creatureIsNotSacrificedAsAColorFixer() {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);

        addCards("Island", 3, ai);
        addCard("Coal Golem", ai); // {3}, Sacrifice: Add {R}{R}{R}
        Card bolt = addCardToZone("Lightning Bolt", ai, ZoneType.Hand);

        SpellAbility sa = bolt.getFirstSpellAbility();
        sa.setActivatingPlayer(ai);
        AssertJUnit.assertFalse(ComputerUtilMana.canPayManaCost(sa, ai, 0, false));
    }

    @Test
    public void preferredColorDoesNotPutTheColorFixerFirst() {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);

        addCards("Plains", 4, ai);
        Card kaleidostone = addCard("Kaleidostone", ai); // {5}, {T}, Sacrifice: Add {W}{U}{B}{R}{G}
        Card paladin = addCardToZone("Ardenvale Paladin", ai, ZoneType.Hand); // {3}{W}, prefers {W} for adamant

        AssertJUnit.assertTrue(payForReal(paladin, ai));
        AssertJUnit.assertTrue(kaleidostone.isInZone(ZoneType.Battlefield));
    }

    @Test
    public void colorFixerGoesAfterTheFilterWhenFiltersGoFirst() {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);

        addCard("Forest", ai);
        addCard("Plains", ai);
        addCard("Knotvine Mystic", ai).setSickness(false); // {1}, {T}: Add {R}{G}{W}
        Card sprites = addCard("Fire Sprites", ai); // {G}, {T}: Add {R}
        sprites.setSickness(false);
        Card giant = addCardToZone("Hill Giant", ai, ZoneType.Hand); // {3}{R}

        AssertJUnit.assertTrue(payForReal(giant, ai));
        AssertJUnit.assertFalse(sprites.isTapped());
    }

    @Test
    public void exhaustManaAbilityIsNotSpentOnAPayment() {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);

        addCard("Forest", ai);
        addCard("Loot, the Pathfinder", ai); // {G}, {T}, Exhaust: Add three mana of any one color
        Card flyingMen = addCardToZone("Flying Men", ai, ZoneType.Hand); // {U}

        SpellAbility sa = flyingMen.getFirstSpellAbility();
        sa.setActivatingPlayer(ai);
        AssertJUnit.assertFalse(ComputerUtilMana.canPayManaCost(sa, ai, 0, false));
    }

    @Test
    public void reflectedSourceWithNothingToReflectDoesNotBlockAFilterPayment() {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);

        addCard("Raffine's Tower", ai); // {T}: Add {W}, {U}, or {B}
        addCard("Talisman of Hierarchy", ai); // {T}: Add {W} or {B}; 1 damage to you
        addCard("Azorius Signet", ai); // {1}, {T}: Add {W}{U}
        Card mox = addCard("Mox Amber", ai); // no legendary creature or planeswalker: produces nothing
        Card talisman = addCardToZone("Pristine Talisman", ai, ZoneType.Hand); // {3}

        AssertJUnit.assertTrue(payForReal(talisman, ai));
        AssertJUnit.assertFalse(mox.isTapped());
    }

    @Test
    public void filterLandAlonePaysWithItsOwnColorlessMana() {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);

        addCard("Twilight Mire", ai); // {T}: Add {C}, or {B/G}, {T}: Add {B}{B}, {B}{G}, or {G}{G}
        Card solRing = addCardToZone("Sol Ring", ai, ZoneType.Hand); // {1}

        AssertJUnit.assertTrue(payForReal(solRing, ai));
    }

    @Test
    public void colorFixerDoesNotGoFirstForGenericMana() {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);

        addCard("Crystal Quarry", ai); // {T}: Add {C}, or {5}, {T}: Add {W}{U}{B}{R}{G}
        addCards("Wastes", 5, ai);
        Card wurmcoil = addCardToZone("Wurmcoil Engine", ai, ZoneType.Hand); // {6}

        AssertJUnit.assertTrue(payForReal(wurmcoil, ai));
    }
}
