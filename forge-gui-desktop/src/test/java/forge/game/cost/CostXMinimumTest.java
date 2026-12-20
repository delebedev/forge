package forge.game.cost;

import forge.ai.AITest;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.card.CounterEnumType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

/**
 * A cost whose X has a minimum ("Remove one or more +1/+1 counters", "X can't be 0") can't be paid when the
 * other parts of the cost allow less than that minimum.
 */
public class CostXMinimumTest extends AITest {

    private SpellAbility activated(final Card c, final Class<? extends CostPart> part, final Player p) {
        final SpellAbility sa = c.getSpellAbilities().stream()
                .filter(a -> a.isActivatedAbility() && a.getPayCosts().getCostPartByType(part) != null)
                .findFirst().orElseThrow();
        sa.setActivatingPlayer(p);
        return sa;
    }

    private boolean canPay(final SpellAbility sa, final Player p) {
        return sa.getPayCosts().canPay(sa, p, false);
    }

    @Test
    public void removingOneOrMoreCountersNeedsACounter() {
        // Arcee, Sharpshooter: {1}, Remove one or more +1/+1 counters from Arcee: it deals that much damage
        final Game game = initAndCreateGame();
        final Player p = game.getPlayers().get(1);
        final Card arcee = addCard("Arcee, Sharpshooter", p);
        final SpellAbility ability = activated(arcee, CostRemoveCounter.class, p);
        assertFalse(canPay(ability, p));
        assertEquals(ability.getPayCosts().getMaxForNonManaX(ability, p, false), Integer.valueOf(0));

        arcee.setCounters(CounterEnumType.P1P1, 2);
        assertTrue(canPay(ability, p));
        assertEquals(ability.getPayCosts().getMaxForNonManaX(ability, p, false), Integer.valueOf(2));
    }

    @Test
    public void sacrificingXWithXNotZeroNeedsSomethingToSacrifice() {
        // Ruthless Technomancer: {2}{B}, Sacrifice X artifacts: return a creature with power X or less; X can't be 0
        final Game game = initAndCreateGame();
        final Player p = game.getPlayers().get(1);
        final SpellAbility ability = activated(addCard("Ruthless Technomancer", p), CostSacrifice.class, p);
        assertFalse(canPay(ability, p));
        addCard("Ornithopter", p);
        assertTrue(canPay(ability, p));
    }

    @Test
    public void craftingWithOneOrMoreNeedsOne() {
        // Saheeli's Lattice: Craft with one or more Dinosaurs
        final Game game = initAndCreateGame();
        final Player p = game.getPlayers().get(1);
        final SpellAbility craft = activated(addCard("Saheeli's Lattice", p), CostExile.class, p);
        assertFalse(canPay(craft, p));
        addCardToZone("Raging Regisaur", p, ZoneType.Graveyard);
        assertTrue(canPay(craft, p));
    }
}
