package forge.ai;

import forge.card.mana.ManaCost;
import forge.card.mana.ManaCostParser;
import forge.game.Game;
import forge.game.ability.AbilityFactory;
import forge.game.card.Card;
import forge.game.mana.ManaCostBeingPaid;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import forge.gamesimulationtests.util.PlayerControllerForTests;
import org.testng.AssertJUnit;
import org.testng.annotations.Test;

import java.util.Arrays;

public class ComputerUtilManaSacrificeTest extends AITest {
    /** The Auto button pays for a human, and a host asks, under a temporary AI controller. */
    private static void payAsAHuman(final Player p) {
        p.dangerouslySetController(new PlayerControllerForTests(p.getGame(), p, p.getLobbyPlayer()));
        p.addController(Long.MAX_VALUE, null, new PlayerControllerAi(p.getGame(), p, p.getOriginalLobbyPlayer()), false);
    }

    private boolean canPay(Player player, String spellName) {
        payAsAHuman(player);
        SpellAbility spell = addCardToZone(spellName, player, ZoneType.Hand).getFirstSpellAbility();
        spell.setActivatingPlayer(player);
        final boolean payable = ComputerUtilMana.canPayManaCost(spell, player, 0, false);
        player.removeController(Long.MAX_VALUE, false);
        return payable;
    }

    @Test
    public void repeatableSourceReservesDistinctSacrificesWithoutChangingTheBoard() {
        Game game = initAndCreateGame();
        Player player = game.getPlayers().get(1);
        addCard("Utopia Mycon", player);
        addTokens("g_1_1_saproling", 2, player);
        AssertJUnit.assertTrue(canPay(player, "Golgari Charm"));
        AssertJUnit.assertEquals(3, player.getCardsIn(ZoneType.Battlefield).size());
        AssertJUnit.assertEquals(0, player.getManaPool().totalMana());
        AssertJUnit.assertTrue(canPay(player, "Golgari Charm"));
    }

    @Test
    public void oneSacrificeCannotFundTwoMana() {
        Player player = initAndCreateGame().getPlayers().get(1);
        addCard("Utopia Mycon", player);
        addTokens("g_1_1_saproling", 1, player);
        AssertJUnit.assertFalse(canPay(player, "Golgari Charm"));
    }

    @Test
    public void twoSourcesCannotSpendTheSameSacrifice() {
        Player player = initAndCreateGame().getPlayers().get(1);
        addCards("Utopia Mycon", 2, player);
        addTokens("g_1_1_saproling", 1, player);
        AssertJUnit.assertFalse(canPay(player, "Golgari Charm"));
    }

    @Test
    public void sourceModesShareSacrificeResources() {
        Player player = initAndCreateGame().getPlayers().get(1);
        Card source = addCard("Grizzly Bears", player);
        source.addSpellAbility(AbilityFactory.getAbility("AB$ Mana | Cost$ Sac<1/Saproling> | Produced$ B", source));
        source.addSpellAbility(AbilityFactory.getAbility("AB$ Mana | Cost$ Sac<1/Saproling> | Produced$ G", source));
        addTokens("g_1_1_saproling", 1, player);
        AssertJUnit.assertFalse(canPay(player, "Golgari Charm"));
        addTokens("g_1_1_saproling", 1, player);
        AssertJUnit.assertTrue(canPay(player, "Golgari Charm"));
    }

    @Test
    public void exhaustedSacrificeSourceCannotProduceMana() {
        Player player = initAndCreateGame().getPlayers().get(1);
        addCard("Utopia Mycon", player);
        AssertJUnit.assertFalse(canPay(player, "Golgari Charm"));
    }

    @Test
    public void tappedAndSelfSacrificingSourcesAreNotReusable() {
        Player player = initAndCreateGame().getPlayers().get(1);
        Card land = addCard("Command Tower", player);
        land.setTapped(true);
        addCard("Lotus Petal", player);
        AssertJUnit.assertFalse(canPay(player, "Golgari Charm"));
    }

    @Test
    public void tapSacrificeCostCannotRepeatEvenWithMoreResources() {
        Player player = initAndCreateGame().getPlayers().get(1);
        Card source = addCard("Sol Ring", player);
        source.addSpellAbility(AbilityFactory.getAbility("AB$ Mana | Cost$ T Sac<1/Saproling> | Produced$ Any", source));
        addTokens("g_1_1_saproling", 2, player);
        AssertJUnit.assertFalse(canPay(player, "Golgari Charm"));
    }

    @Test
    public void activationLimitPreventsRepeatEvenWithMoreResources() {
        Player player = initAndCreateGame().getPlayers().get(1);
        Card source = addCard("Grizzly Bears", player);
        source.addSpellAbility(AbilityFactory.getAbility("AB$ Mana | Cost$ Sac<1/Saproling> | Produced$ Any | ActivationLimit$ 1", source));
        addTokens("g_1_1_saproling", 2, player);
        AssertJUnit.assertFalse(canPay(player, "Golgari Charm"));
    }

    @Test
    public void autoPaymentForAHumanCountsEachSacrificeOnce() {
        final Object[][] boards = {
            {"B B", false, "Phyrexian Altar", "Blood Pet"},
            {"3", false, "Phyrexian Altar", "Ashnod's Altar", "Grizzly Bears"},
            {"B B B", false, "Phyrexian Tower", "Phyrexian Altar", "Grizzly Bears"},
            {"3", false, "Phyrexian Altar", "Phyrexian Altar", "Grizzly Bears", "Grizzly Bears"},
            {"B B", true, "Phyrexian Altar", "Blood Pet", "Grizzly Bears"},
            {"3", true, "Ashnod's Altar", "Phyrexian Altar", "Grizzly Bears", "Grizzly Bears"},
        };
        for (final Object[] board : boards) {
            for (final boolean test : new boolean[] {true, false}) {
                final Player p = initAndCreateGame().getPlayers().get(1);
                payAsAHuman(p);
                for (int i = 2; i < board.length; i++) {
                    addCard((String) board[i], p);
                }
                final SpellAbility spell = addCardToZone("Grizzly Bears", p, ZoneType.Hand).getFirstSpellAbility();
                spell.setActivatingPlayer(p);
                final ManaCostBeingPaid cost = new ManaCostBeingPaid(new ManaCost(new ManaCostParser((String) board[0])));
                final boolean paid = test ? ComputerUtilMana.canPayManaCost(cost, spell, p, false)
                        : ComputerUtilMana.payManaCost(cost, spell, p, false);
                AssertJUnit.assertEquals(String.join(", ", Arrays.copyOfRange(board, 2, board.length, String[].class))
                        + (test ? " asked for " : " paying ") + board[0], board[1], paid);
            }
        }
    }
}
