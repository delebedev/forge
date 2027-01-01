package forge.ai;

import forge.card.mana.ManaCost;
import forge.card.mana.ManaCostParser;
import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.card.CardCollection;
import forge.game.mana.ManaCostBeingPaid;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import forge.gamesimulationtests.util.PlayerControllerForTests;
import org.testng.annotations.Test;

import java.util.List;
import java.util.stream.Collectors;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class ComputerUtilManaTapCostTest extends AITest {
    private Player humanBoard() {
        final Player player = initAndCreateGame().getPlayers().get(1);
        player.dangerouslySetController(new PlayerControllerForTests(player.getGame(), player, player.getLobbyPlayer()));
        player.addController(Long.MAX_VALUE, null,
                new PlayerControllerAi(player.getGame(), player, player.getOriginalLobbyPlayer()), false);
        return player;
    }

    private SpellAbility spell(final Player player, final String name) {
        final SpellAbility sa = addCardToZone(name, player, ZoneType.Hand).getFirstSpellAbility();
        sa.setActivatingPlayer(player);
        return sa;
    }

    private static ManaCostBeingPaid remaining(final String cost) {
        return new ManaCostBeingPaid(new ManaCost(new ManaCostParser(cost)));
    }

    private void checkPayment(final Player player, final SpellAbility spell, final ManaCostBeingPaid cost,
            final boolean expected, final String label, final List<Card> helpers) {
        helpers.forEach(cost::addTappedToReduce);
        final List<Card> tapped = player.getCardsIn(ZoneType.Battlefield).stream()
                .filter(Card::isTapped).collect(Collectors.toList());
        final boolean estimate = ComputerUtilMana.canPayManaCost(cost, spell, player, false);
        final boolean plan = ComputerUtilMana.getManaPaymentPlan(cost, spell, player, false) != null;
        assertEquals(player.getCardsIn(ZoneType.Battlefield).stream().filter(Card::isTapped)
                .collect(Collectors.toList()), tapped, label + " changed the board");
        assertEquals(player.getManaPool().totalMana(), 0, label + " floated mana during a probe");
        helpers.forEach(card -> card.tap(spell, player));
        if (spell.getPayCosts().hasTapCost()) {
            spell.getHostCard().tap(spell, player);
        }
        final boolean paid = ComputerUtilMana.payManaCost(cost, spell, player, false);
        assertEquals(paid, expected, label + " real");
        assertEquals(estimate, paid, label + " estimate");
        assertEquals(plan, paid, label + " plan");
    }

    @Test
    public void aTapAnotherSourceCanSpendEachEligiblePermanentOnce() {
        for (int relics = 0; relics <= 4; relics++) {
            for (int myrs = 0; myrs <= 3; myrs++) {
                final Player player = humanBoard();
                addCard("Urza, Lord High Artificer", player);
                addCards("Darksteel Relic", relics, player);
                addCards("Silver Myr", myrs, player).forEach(card -> card.setSickness(false));
                checkPayment(player, spell(player, "Mystic Forge"), remaining("4"), relics + myrs >= 4,
                        relics + " relics and " + myrs + " myrs", List.of());
            }
        }
    }

    @Test
    public void theManaSourceCannotPayItsOwnTapTwice() {
        for (final boolean hasForest : List.of(false, true)) {
            final Player player = humanBoard();
            addCard("Jaspera Sentinel", player).setSickness(false);
            addCards("Grizzly Bears", 3, player);
            if (hasForest) {
                addCard("Forest", player);
            }
            checkPayment(player, spell(player, "Grizzly Bears"), remaining("1 G"), hasForest,
                    "own tap, with Forest = " + hasForest, List.of());
        }
    }

    @Test
    public void aTappedManaSourceCanStillTapAnotherPermanent() {
        for (final boolean hasCreature : List.of(false, true)) {
            final Player player = humanBoard();
            final Card relic = addCard("Relic of Legends", player);
            if (hasCreature) {
                addCard("Isamaru, Hound of Konda", player);
            }
            final SpellAbility spell = spell(player, "Boros Signet");
            if (hasCreature) {
                final List<ComputerUtilMana.PaymentStep> plan = ComputerUtilMana.getManaPaymentPlan(
                        remaining("2"), spell, player, false);
                final SpellAbility first = plan.get(0).ability();
                assertEquals(first.getHostCard(), relic);
                assertTrue(first.getPayCosts().hasTapCost(), "the source taps itself first");
            }
            checkPayment(player, spell, remaining("2"), hasCreature, "Relic with creature = " + hasCreature, List.of());
        }
    }

    @Test
    public void theAbilityBeingPaidForReservesItsOwnTap() {
        for (int relics = 2; relics <= 3; relics++) {
            final Player player = humanBoard();
            addCard("Urza, Lord High Artificer", player);
            final Card staff = addCard("Staff of Domination", player);
            addCards("Darksteel Relic", relics, player);
            final SpellAbility ability = staff.getSpellAbilities().stream()
                    .filter(sa -> sa.getApi() == ApiType.Untap && sa.getPayCosts().hasTapCost()).findFirst().orElseThrow();
            ability.setActivatingPlayer(player);
            checkPayment(player, ability, remaining("3"), relics == 3, "the staff and " + relics + " relics", List.of());
        }
    }

    @Test
    public void aHelperCannotPayAnotherTapCost() {
        for (final boolean hasSpare : List.of(false, true)) {
            final Player player = humanBoard();
            addCard("Urza, Lord High Artificer", player);
            final Card chosen = addCard("Darksteel Relic", player);
            addCard("Darksteel Relic", player);
            if (hasSpare) {
                addCard("Darksteel Relic", player);
            }
            checkPayment(player, spell(player, "Reverse Engineer"), remaining("U U"), hasSpare,
                    "an improvise helper, with spare = " + hasSpare, List.of(chosen));

            final Player green = humanBoard();
            addCard("Meria, Scholar of Antiquity", green);
            final Card creature = addCard("Memnite", green);
            addCards("Darksteel Relic", hasSpare ? 3 : 2, green);
            checkPayment(green, spell(green, "Chord of Calling"), remaining("G G G"), hasSpare,
                    "a convoke helper, with spare = " + hasSpare, List.of(creature));
        }
    }

    @Test
    public void twoManaAbilitiesCannotChooseTheSamePermanents() {
        for (int relics = 3; relics <= 4; relics++) {
            final Player player = humanBoard();
            addCard("Urza, Lord High Artificer", player);
            addCard("Meria, Scholar of Antiquity", player);
            addCards("Darksteel Relic", relics, player);
            checkPayment(player, spell(player, "Mystic Forge"), remaining("G G U U"), relics == 4,
                    "two abilities with " + relics + " shared permanents", List.of());
        }
    }

    @Test
    public void theAiReservesManaTapsWhenCheckingAnAdditionalTapCost() {
        final Player player = initAndCreateGame().getPlayers().get(1);
        addCard("Urza, Lord High Artificer", player);
        addCard("Darksteel Relic", player);
        addCard("Plains", player);
        addCard("Forest", player);
        final SpellAbility spell = spell(player, "Warlord's Elite");
        assertTrue(ComputerUtilMana.canPayManaCost(spell, player, 0, false));
        assertFalse(ComputerUtilCost.checkTapTypeCost(player, spell.getPayCosts(), spell.getHostCard(), spell,
                new CardCollection(AiCardMemory.getMemorySet(player, AiCardMemory.MemorySet.PAYS_TAP_COST))));
    }

    @Test
    public void sunburstStillPaysIfOnlyOneRepeatableSourceCanPay() {
        final Player player = humanBoard();
        addCard("Urza, Lord High Artificer", player);
        addCards("Darksteel Relic", 4, player);
        checkPayment(player, spell(player, "Etched Oracle"), remaining("4"), true, "one repeatable source", List.of());
    }

    @Test
    public void sunburstCanUseBothAbilitiesOfTheSameManaSource() {
        final Player player = humanBoard();
        final Card relic = addCard("Relic of Legends", player);
        addCard("Isamaru, Hound of Konda", player);
        addCards("Plains", 2, player);
        final SpellAbility spell = spell(player, "Etched Oracle");
        final List<ComputerUtilMana.PaymentStep> plan = ComputerUtilMana.getManaPaymentPlan(remaining("4"), spell, player, false);
        checkPayment(player, spell, remaining("4"), true, "sunburst with two abilities on one source", List.of());
        final List<SpellAbility> uses = plan.stream().map(ComputerUtilMana.PaymentStep::ability)
                .filter(sa -> sa.getHostCard().equals(relic)).collect(Collectors.toList());
        assertEquals(uses.size(), 2);
        assertTrue(uses.get(0).getPayCosts().hasTapCost(), "the source taps itself first");
    }

    @Test
    public void sunburstPaysTheRestIfTheCreatureTappedEarlierCouldMakeAnExtraColour() {
        for (final int plains : List.of(1, 2)) {
            final Player player = humanBoard();
            addCard("Relic of Legends", player);
            addCard("Gilanra, Caller of Wirewood", player).setSickness(false);
            addCards("Plains", plains, player);
            checkPayment(player, spell(player, "Etched Oracle"), remaining("4"), plains == 2,
                    "sunburst with a green mana creature and " + plains + " Plains", List.of());
        }
    }

    @Test
    public void aPermanentSacrificedForEarlierManaCannotBeTappedLater() {
        for (final boolean hasSpare : List.of(false, true)) {
            final Player player = humanBoard();
            addCard("The Massive Zatcatl", player);
            addCard("Swamp", player);
            addCard("Blood Pet", player);
            addCards("Grizzly Bears", hasSpare ? 5 : 4, player);
            checkPayment(player, spell(player, "Archon of Cruelty"), remaining("6 B B"), hasSpare,
                    "sacrifice before taps, with spare = " + hasSpare, List.of());
        }
    }

    @Test
    public void repeatedManaKeepsTheTapTypeAndSpendingRestriction() {
        final Player player = humanBoard();
        addCard("Grand Architect", player);
        final Card blue = addCard("Sage of Epityr", player);
        addCard("Grizzly Bears", player);
        final SpellAbility artifact = spell(player, "Mystic Forge");
        assertFalse(ComputerUtilMana.canPayManaCost(remaining("4"), spell(player, "Wrath of God"), player, false));
        blue.setTapped(true);
        assertFalse(ComputerUtilMana.canPayManaCost(remaining("4"), artifact, player, false));
        blue.setTapped(false);
        checkPayment(player, artifact, remaining("4"), true, "two blue creatures for an artifact", List.of());
    }
}
