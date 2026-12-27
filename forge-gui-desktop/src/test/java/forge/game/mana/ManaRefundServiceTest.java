package forge.game.mana;

import forge.ai.ComputerUtil;
import forge.ai.ComputerUtilMana;
import forge.ai.simulation.SimulationTest;
import forge.card.mana.ManaAtom;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import org.testng.AssertJUnit;
import org.testng.annotations.Test;

import java.util.ArrayList;
import java.util.List;

public class ManaRefundServiceTest extends SimulationTest {

    @Test
    public void testRefundedManaTapDoesNotConsumeFirstTap() {
        assertFirstTapAfterRefund(false);
    }

    @Test
    public void testRefundedManaTapPreservesAnEarlierTapThroughUntap() {
        assertFirstTapAfterRefund(true);
    }

    private void assertFirstTapAfterRefund(boolean earlierTap) {
        Game game = initAndCreateGame();
        Player player = game.getPlayers().get(0);
        Player opponent = game.getPlayers().get(1);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, player);

        Card elf = addCard("Llanowar Elves", player);
        elf.setSickness(false); // The Elf has been under this player's control since before the turn.
        Card committed = addCard("Forest", player);
        Card opposingLand = addCard("Mountain", opponent);
        addCard("Plains", player);
        addCard("Island", player);
        Card uncast = addCardToZone("Bear Cub", player, ZoneType.Hand);
        Card captain = addCardToZone("Captain America, Living Legend", player, ZoneType.Hand);
        game.getAction().checkStateEffects(true);

        activateMana(committed);
        activateMana(opposingLand);
        if (earlierTap) {
            activateMana(elf);
            AssertJUnit.assertTrue(elf.untap());
        }
        int initialMana = player.getManaPool().totalMana();

        SpellAbility payment = uncast.getFirstSpellAbility();
        payment.setActivatingPlayer(player);
        ManaCostBeingPaid cost = new ManaCostBeingPaid(payment.getPayCosts().getTotalMana());
        SpellAbility mana = activateMana(elf);
        AssertJUnit.assertTrue(mana.isUndoable());
        player.getManaPool().payManaFromAbility(payment, cost, mana);
        AssertJUnit.assertFalse(cost.isPaid());
        new ManaRefundService(payment).refundManaPaid();

        AssertJUnit.assertFalse(elf.isTapped());
        AssertJUnit.assertEquals(initialMana, player.getManaPool().totalMana());
        AssertJUnit.assertTrue(committed.isTapped());
        AssertJUnit.assertTrue(opposingLand.isTapped());
        AssertJUnit.assertEquals(1, opponent.getManaPool().totalMana());

        SpellAbility cast = captain.getFirstSpellAbility();
        cast.setActivatingPlayer(player);
        AssertJUnit.assertTrue(ComputerUtil.playStack(cast, player, game));
        game.getStack().resolveStack();
        AssertJUnit.assertNotNull(findCardWithName(game, captain.getName()));
        activateMana(elf);
        game.getTriggerHandler().runWaitingTriggers();
        game.getStack().addAllTriggeredAbilitiesToStack();
        AssertJUnit.assertEquals("Captain America sees only a real first tap", earlierTap ? 0 : 1, game.getStack().size());
        if (!earlierTap) {
            game.getStack().resolveStack();
            AssertJUnit.assertFalse("Captain America untaps the elf on its first tap", elf.isTapped());
            activateMana(elf);
            game.getTriggerHandler().runWaitingTriggers();
            game.getStack().addAllTriggeredAbilitiesToStack();
            AssertJUnit.assertTrue("the committed tap still counts", elf.isTapped());
            AssertJUnit.assertTrue(game.getStack().isEmpty());
        }
    }

    private static SpellAbility activateMana(Card card) {
        Player controller = card.getController();
        SpellAbility mana = card.getManaAbilities().get(0).copy(controller);
        AssertJUnit.assertTrue(ComputerUtil.playNoStack(controller, mana, controller.getGame(), false));
        return mana;
    }

    /**
     * Tests that mana is refunded to the player stored in the Mana object.
     */
    @Test
    public void testManaRefundsToManaPlayer() {
        Game game = initAndCreateGame();
        Player caster = game.getPlayers().get(1);
        Player manaOwner = game.getPlayers().get(0);

        Card land = addCard("Island", manaOwner);
        Mana mana = new Mana((byte) ManaAtom.BLUE, land, null, manaOwner);

        Card spell = addCardToZone("Bear Cub", caster, ZoneType.Hand);
        SpellAbility castSpell = spell.getFirstSpellAbility();
        castSpell.setActivatingPlayer(caster);
        castSpell.getPayingMana().add(mana);

        new ManaRefundService(castSpell).refundManaPaid();

        AssertJUnit.assertEquals(1, manaOwner.getManaPool().totalMana());
        AssertJUnit.assertEquals(0, caster.getManaPool().totalMana());
    }

    /**
     * CR 728.1: when a cancelled payment is reversed, a mana ability whose mana was
     * spent on another mana ability that is NOT reversed stays as it is. Cabal
     * Coffers ({2},{T}: add {B} for each Swamp) is not undoable (its Amount is X),
     * so cancelling a cast paid with its mana must leave Coffers, its mana and the
     * two Swamps that paid for it untouched. Before the fix the two Swamps untapped
     * while Coffers stayed tapped with its mana in the pool: two free mana.
     */
    @Test
    public void testCancelledCastDoesNotRefundPaymentOfNonUndoableManaAbility() {
        Game game = initAndCreateGame();
        Player p = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, p);

        Card swampA = addCard("Swamp", p);
        Card swampB = addCard("Swamp", p);
        Card coffers = addCard("Cabal Coffers", p);
        Card hymn = addCardToZone("Hymn to Tourach", p, ZoneType.Hand);
        game.getAction().checkStateEffects(true);

        // Activate Coffers as a player does mid-payment: its {2} is paid by the two Swamps.
        SpellAbility coffersMana = coffers.getManaAbilities().get(0);
        coffersMana.setActivatingPlayer(p);
        AssertJUnit.assertTrue(ComputerUtil.playNoStack(p, coffersMana, game, false));
        AssertJUnit.assertTrue(swampA.isTapped());
        AssertJUnit.assertTrue(swampB.isTapped());
        AssertJUnit.assertTrue(coffers.isTapped());
        AssertJUnit.assertEquals(2, p.getManaPool().totalMana());
        AssertJUnit.assertFalse(coffersMana.isUndoable());

        // Spend Coffers' mana on the spell being cast ...
        SpellAbility cast = hymn.getFirstSpellAbility();
        cast.setActivatingPlayer(p);
        ManaCostBeingPaid cost = new ManaCostBeingPaid(cast.getPayCosts().getTotalMana());
        p.getManaPool().payManaFromAbility(cast, cost, coffersMana);
        AssertJUnit.assertTrue(cost.isPaid());
        AssertJUnit.assertEquals(0, p.getManaPool().totalMana());

        // ... then cancel the cast.
        new ManaRefundService(cast).refundManaPaid();

        // Coffers cannot be reversed, so neither can the Swamps that paid for it.
        AssertJUnit.assertEquals(2, p.getManaPool().totalMana());
        AssertJUnit.assertTrue(coffers.isTapped());
        AssertJUnit.assertTrue(swampA.isTapped());
        AssertJUnit.assertTrue(swampB.isTapped());
    }

    /** Starts a real automatic payment for the card in hand that cannot complete, then reverses it as a cancelled cast does. */
    private static void failPaymentAndRefund(Card card, Player p) {
        SpellAbility cast = card.getFirstSpellAbility();
        cast.setActivatingPlayer(p);
        ManaCostBeingPaid cost = new ManaCostBeingPaid(cast.getPayCosts().getTotalMana());
        AssertJUnit.assertFalse(ComputerUtilMana.payManaCost(cost, cast, p, false));
        new ManaRefundService(cast).refundManaPaid();
    }

    /**
     * A failed payment that activated a Signet, paid the Signet with a land and spent a Signet mana on a
     * filter land reverses all of them: every source untaps and no mana is left floating.
     */
    @Test
    public void testFailedPaymentThroughSignetAndFilterReversesEverySource() {
        Game game = initAndCreateGame();
        Player p = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, p);

        List<Card> sources = new ArrayList<>();
        sources.add(addCard("Orzhov Signet", p));
        sources.add(addCard("Wastes", p));
        sources.add(addCard("Fetid Heath", p));
        sources.add(addCard("Nomad Outpost", p));
        Card zurgo = addCardToZone("Zurgo Helmsmasher", p, ZoneType.Hand); // {2}{R}{W}{B}
        game.getAction().checkStateEffects(true);

        failPaymentAndRefund(zurgo, p);

        AssertJUnit.assertEquals(0, p.getManaPool().totalMana());
        for (Card source : sources) {
            AssertJUnit.assertFalse(source.getName() + " stays tapped", source.isTapped());
        }
    }

    /** Mana floating before a failed payment is back in the pool afterwards, still attributed to its source. */
    @Test
    public void testFailedPaymentKeepsFloatingManaAndItsSource() {
        Game game = initAndCreateGame();
        Player p = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, p);

        addCard("Wastes", p);
        Card signet = addCard("Orzhov Signet", p);
        Card heath = addCard("Fetid Heath", p);
        Card outpost = addCard("Nomad Outpost", p);
        Card zurgo = addCardToZone("Zurgo Helmsmasher", p, ZoneType.Hand); // {2}{R}{W}{B}
        game.getAction().checkStateEffects(true);

        SpellAbility signetMana = signet.getManaAbilities().get(0);
        signetMana.setActivatingPlayer(p);
        AssertJUnit.assertTrue(ComputerUtil.playNoStack(p, signetMana, game, false));
        AssertJUnit.assertEquals(2, p.getManaPool().totalMana());

        failPaymentAndRefund(zurgo, p);

        AssertJUnit.assertEquals(2, p.getManaPool().totalMana());
        for (Mana mana : p.getManaPool()) {
            AssertJUnit.assertEquals(signet.getName(), mana.getSourceCard().getName());
        }
        AssertJUnit.assertFalse(heath.isTapped());
        AssertJUnit.assertFalse(outpost.isTapped());
    }
}
