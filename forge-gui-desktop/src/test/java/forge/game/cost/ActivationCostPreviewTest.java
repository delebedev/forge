package forge.game.cost;

import forge.ai.AITest;
import forge.ai.ComputerUtilMana;
import forge.game.Game;
import forge.game.mana.ManaCostBeingPaid;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.CostPaymentStack;
import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;

public class ActivationCostPreviewTest extends AITest {
    private SpellAbility setupBay(final Player player) {
        addCard("Tezzeret, Betrayer of Flesh", player);
        addCard("Ornithopter", player);
        return addBay(player);
    }

    private SpellAbility addBay(final Player player) {
        final SpellAbility bay = addCard("Repurposing Bay", player).getSpellAbilities().stream()
                .filter(SpellAbility::isActivatedAbility).findFirst().orElseThrow();
        bay.setActivatingPlayer(player);
        return bay;
    }

    private void activateLand(final Game game, final Player player, final String name) {
        final SpellAbility mana = addCard(name, player).getManaAbilities().get(0);
        mana.setActivatingPlayer(player);
        game.getStack().addAbilityActivatedThisTurn(mana);
        mana.getHostCard().setTapped(true);
    }

    private int adjustMana(final SpellAbility bay, final Player player, final boolean test) {
        final ManaCostBeingPaid mana = new ManaCostBeingPaid(bay.getPayCosts().getTotalMana());
        assertTrue(CostAdjustment.adjust(mana, bay, player, null, test, false));
        return mana.getGenericManaAmount();
    }

    @Test
    public void previewCountsTheProspectiveActivation() {
        final Game game = initAndCreateGame();
        final Player player = game.getPlayers().get(1);
        final SpellAbility bay = setupBay(player);

        assertEquals(adjustMana(bay, player, true), 0);
        assertTrue(ComputerUtilMana.canPayManaCost(bay, player, 0, false));
        activateLand(game, player, "Swamp");
        assertEquals(adjustMana(bay, player, true), 0);
        assertTrue(ComputerUtilMana.canPayManaCost(bay, player, 0, false));
        activateLand(game, player, "Darksteel Citadel");
        assertEquals(adjustMana(bay, player, true), 2);
        assertFalse(ComputerUtilMana.canPayManaCost(bay, player, 0, false));
        assertEquals(game.getStack().getAbilityActivatedThisTurn().size(), 2);
        assertNull(game.costPaymentStack.peek());
        assertFalse(bay.getHostCard().isTapped());
    }

    @Test
    public void previewCountsAnExistingPaymentOnlyOnce() {
        final Game game = initAndCreateGame();
        final Player player = game.getPlayers().get(1);
        final SpellAbility bay = setupBay(player);
        final Cost bayCost = bay.getPayCosts();
        final CostPaymentStack.Entry payment = game.costPaymentStack.push(bayCost.getCostMana(), new CostPayment(bayCost, bay));
        try {
            assertEquals(adjustMana(bay, player, true), adjustMana(bay, player, false));
            assertEquals(adjustMana(bay, player, true), 0);
            final SpellAbility other = addBay(player);
            assertEquals(adjustMana(other, player, true), 2);
            assertSame(game.costPaymentStack.peek(), payment);
        } finally {
            game.costPaymentStack.pop();
        }
        assertNull(game.costPaymentStack.peek());
    }
}
