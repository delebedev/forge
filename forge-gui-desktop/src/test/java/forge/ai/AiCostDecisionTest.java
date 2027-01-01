package forge.ai;

import static org.testng.AssertJUnit.assertEquals;
import static org.testng.AssertJUnit.assertNotNull;
import static org.testng.AssertJUnit.assertNull;

import org.testng.annotations.Test;

import forge.game.Game;
import forge.game.ability.AbilityFactory;
import forge.game.card.Card;
import forge.game.card.CounterEnumType;
import forge.game.cost.CostRemoveCounter;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;

public class AiCostDecisionTest extends AITest {

    @Test
    public void doesNotPayWithCountersOfASourceThatLeftTheBattlefield() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(1);
        final Card verazol = addCard("Verazol, the Split Current", ai);
        verazol.setCounters(CounterEnumType.P1P1, 4);
        final SpellAbility copy = AbilityFactory.getAbility(verazol, "TrigCopy");
        copy.setActivatingPlayer(ai);
        final CostRemoveCounter cost = copy.getPayCosts().getCostPartByType(CostRemoveCounter.class);

        assertNotNull(new AiCostDecision(ai, copy, true).visit(cost));

        game.getAction().moveToGraveyard(verazol, null);

        assertEquals(4, verazol.getCounters(CounterEnumType.P1P1));
        assertNull(new AiCostDecision(ai, copy, true).visit(cost));
    }
}
