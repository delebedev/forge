package forge.ai;

import forge.game.Game;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import org.testng.AssertJUnit;
import org.testng.annotations.Test;

/**
 * {@link ManaPaymentPlanning#canPayManaCostAtSomeSacrificeX}: a spell whose "sacrifice any number" additional cost
 * reduces its mana cost can be paid when some number of sacrifices leaves the rest payable.
 */
public class ComputerUtilManaSacrificeXTest extends AITest {
    private static final String DARGO = "Dargo, the Shipwrecker";

    private Player board() {
        Game game = initAndCreateGame();
        Player player = game.getPlayers().get(1);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, player);
        return player;
    }

    private boolean canPayAtSomeX(Player player, String spellName) {
        SpellAbility spell = addCardToZone(spellName, player, ZoneType.Hand).getFirstSpellAbility();
        spell.setActivatingPlayer(player);
        boolean result = ManaPaymentPlanning.canPayManaCostAtSomeSacrificeX(spell, player, 0, false);
        AssertJUnit.assertNull("X stays unannounced", spell.getXManaCostPaid());
        return result;
    }

    @Test
    public void threeSacrificedArtifactsLeaveOnlyRed() {
        Player player = board();
        addCard("Mountain", player);
        addCards("Mind Stone", 3, player);
        SpellAbility spell = addCardToZone(DARGO, player, ZoneType.Hand).getFirstSpellAbility();
        spell.setActivatingPlayer(player);
        AssertJUnit.assertFalse("with X unannounced nothing is sacrificed", ComputerUtilMana.canPayManaCost(spell, player, 0, false));
        AssertJUnit.assertTrue(ManaPaymentPlanning.canPayManaCostAtSomeSacrificeX(spell, player, 0, false));
    }

    @Test
    public void sacrificingEverythingCanStillFallShort() {
        Player player = board();
        addCard("Mountain", player);
        addCard("Mind Stone", player);
        AssertJUnit.assertFalse(canPayAtSomeX(player, DARGO));
    }

    @Test
    public void aTreasureCannotBothPayAndBeSacrificed() {
        Player player = board();
        addCard("Mountain", player);
        addTokens("c_a_treasure_sac", 2, player);
        AssertJUnit.assertFalse(canPayAtSomeX(player, DARGO));
        AssertJUnit.assertTrue(!player.getCardsIn(ZoneType.Battlefield).anyMatch(c -> c.isUsedToPay()));
    }

    @Test
    public void aSmallerSacrificeLeavesATreasureToPay() {
        Player player = board();
        addCards("Island", 2, player);
        addTokens("c_a_treasure_sac", 4, player);
        AssertJUnit.assertTrue(canPayAtSomeX(player, DARGO));
    }

    @Test
    public void aSacrificedManaRockPaysBeforeATreasureIsSpent() {
        Player player = board();
        addCards("Island", 3, player);
        addCard("Mind Stone", player);
        addTokens("c_a_treasure_sac", 1, player);
        AssertJUnit.assertTrue(canPayAtSomeX(player, DARGO));
    }

    @Test
    public void aColorlessSourceIsSacrificedBeforeATreasure() {
        Player player = board();
        addCards("Island", 4, player);
        addTokens("c_a_treasure_sac", 1, player);
        addTokens("c_1_1_eldrazi_scion_sac", 1, player);
        AssertJUnit.assertTrue(canPayAtSomeX(player, DARGO));
    }

    @Test
    public void aTappedTreasureIsSacrificedBeforeAnUntappedOne() {
        Player player = board();
        addCards("Island", 4, player);
        addTokens("c_a_treasure_sac", 1, player);
        addTokens("c_a_treasure_sac", 1, player).get(0).setTapped(true);
        AssertJUnit.assertTrue(canPayAtSomeX(player, DARGO));
    }

    @Test
    public void anAltarCouldSpendASacrificeTheCostNeeds() {
        Player player = board();
        addCard("Mountain", player);
        addCard("Ashnod's Altar", player);
        addCard("Grizzly Bears", player);
        AssertJUnit.assertFalse(canPayAtSomeX(player, DARGO));
    }

    @Test
    public void sacrificedCreaturesReduceTorgaar() {
        Player player = board();
        addCards("Swamp", 2, player);
        addCards("Grizzly Bears", 3, player);
        AssertJUnit.assertTrue(canPayAtSomeX(player, "Torgaar, Famine Incarnate"));
    }
}
