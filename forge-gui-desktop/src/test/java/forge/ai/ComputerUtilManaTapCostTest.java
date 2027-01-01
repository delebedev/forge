package forge.ai;

import forge.card.mana.ManaCost;
import forge.card.mana.ManaCostParser;
import forge.game.ability.ApiType;
import forge.game.card.Card;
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
