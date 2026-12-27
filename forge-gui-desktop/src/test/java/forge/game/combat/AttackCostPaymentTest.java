package forge.game.combat;

import forge.ai.AITest;
import forge.ai.PlayerControllerAi;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.cost.Cost;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.player.PlayerController.AttackCostResult;
import forge.game.spellability.SpellAbility;
import org.testng.annotations.Test;

import java.util.List;
import java.util.Map;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class AttackCostPaymentTest extends AITest {
    @Test
    public void offersOneTaxForTheWholeAttackBeforeCommitting() {
        run(AttackCostResult.PAID, false);
    }

    @Test
    public void declineUntapsAndReopensWithoutPayingSeparately() {
        run(AttackCostResult.DECLINED, false);
    }

    @Test
    public void defaultControllerKeepsIndividualPayments() {
        run(AttackCostResult.NOT_HANDLED, false);
    }

    @Test
    public void unhandledMixedCostsKeepIndividualPayments() {
        run(AttackCostResult.NOT_HANDLED, true);
    }

    private void run(AttackCostResult result, boolean mixed) {
        Game game = initAndCreateGame();
        Player attacker = game.getPhaseHandler().getPlayerTurn();
        Player defender = game.getPlayers().get(0);
        fillLibrary(attacker, 10);
        fillLibrary(defender, 10);
        addCard("Ghostly Prison", defender);
        if (mixed) {
            addCard("Norn's Annex", defender);
        }
        Card bear = addCard("Grizzly Bears", attacker);
        bear.setSickness(false);
        Card lookout = addCard("Steadfast Sentry", attacker);
        lookout.setSickness(false);
        List<Card> attackers = List.of(bear, lookout);

        class Controller extends PlayerControllerAi {
            int declarations;
            int bundles;
            int singles;

            Controller() {
                super(game, attacker, attacker.getLobbyPlayer());
            }

            @Override
            public void declareAttackers(Player who, Combat combat) {
                assertEquals(who, attacker);
                assertTrue(combat.getAttackers().isEmpty());
                assertFalse(bear.isTapped());
                assertFalse(lookout.isTapped());
                combat.addAttacker(bear, defender);
                if (++declarations == 1) {
                    combat.addAttacker(lookout, defender);
                }
            }

            @Override
            public AttackCostResult payAttackCosts(Player who, Map<Card, Cost> costs) {
                assertEquals(who, attacker);
                assertEquals(++bundles, declarations);
                assertEquals(costs.size(), declarations == 1 ? 2 : 1);
                assertTrue(bear.isTapped());
                assertFalse(lookout.isTapped()); // Vigilance leaves its mana abilities usable.
                for (Cost cost : costs.values()) {
                    assertEquals(cost.getTotalMana().getGenericCost(), 2);
                    assertEquals(cost.getTotalMana().isPureGeneric(), !mixed);
                }
                if (result == AttackCostResult.NOT_HANDLED) {
                    return super.payAttackCosts(who, costs);
                }
                return declarations == 1 ? result : AttackCostResult.PAID;
            }

            @Override
            public boolean payCombatCost(Card card, Cost cost, SpellAbility sa, String prompt) {
                ++singles;
                return true;
            }
        }
        Controller controller = new Controller();
        attacker.dangerouslySetController(controller);
        playUntilPhase(game, PhaseType.COMBAT_DECLARE_BLOCKERS);

        boolean retry = result == AttackCostResult.DECLINED;
        assertEquals(controller.declarations, retry ? 2 : 1);
        assertEquals(controller.bundles, controller.declarations);
        assertEquals(controller.singles, result == AttackCostResult.NOT_HANDLED ? 2 : 0);
        assertEquals(game.getPhaseHandler().getCombat().getAttackers().size(), retry ? 1 : 2);
        assertTrue(game.getPhaseHandler().getCombat().getAttackers().containsAll(retry ? List.of(bear) : attackers));
    }
}
