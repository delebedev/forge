package forge.game.combat;

import forge.ai.AITest;
import forge.ai.PlayerControllerAi;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.cost.Cost;
import forge.game.phase.PhaseType;
import forge.game.player.PlaySpellAbility;
import forge.game.player.Player;
import forge.game.player.PlayerController.AttackCostResult;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import org.testng.annotations.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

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

    @Test
    public void masterWarcraftLetsTheOpponentDeclareButNotPay() {
        Game game = initAndCreateGame();
        Player payer = game.getPhaseHandler().getPlayerTurn();
        Player chooser = game.getPlayers().get(0);
        fillLibrary(payer, 10);
        fillLibrary(chooser, 10);
        addCard("Ghostly Prison", chooser);
        addCards("Plains", 4, chooser);
        addCards("Forest", 2, payer);
        Card bear = addCard("Grizzly Bears", payer);
        bear.setSickness(false);

        chooser.dangerouslySetController(new PlayerControllerAi(game, chooser, chooser.getLobbyPlayer()) {
            @Override
            public void declareAttackers(Player who, Combat combat) {
                assertEquals(who, payer);
                combat.addAttacker(bear, chooser);
            }

            @Override
            public AttackCostResult payAttackCosts(Player who, Map<Card, Cost> costs) {
                throw new AssertionError("The chooser is not allowed to authorize the tax");
            }
        });
        Card warcraft = addCardToZone("Master Warcraft", chooser, ZoneType.Hand);
        SpellAbility spell = warcraft.getSpellAbilities().get(0);
        spell.setActivatingPlayer(chooser);
        assertTrue(new PlaySpellAbility(chooser.getController(), spell).playAbility(true, false, false));
        playUntilStackClear(game);
        assertEquals(payer.getDeclaresAttackers(), chooser);

        playUntilPhase(game, PhaseType.COMBAT_DECLARE_BLOCKERS);
        assertTrue(game.getPhaseHandler().getCombat().getAttackers().contains(bear));
        assertEquals(payer.getCardsIn(ZoneType.Battlefield).stream().filter(c -> c.isLand() && c.isTapped()).count(), 2L);
    }

    @Test
    public void exertIsOnlyPaidOnTheAcceptedRetry() {
        optionalAttackCostOnRetry(false);
    }

    @Test
    public void enlistIsOnlyPaidOnTheAcceptedRetry() {
        optionalAttackCostOnRetry(true);
    }

    private void optionalAttackCostOnRetry(boolean enlist) {
        Game game = initAndCreateGame();
        Player payer = game.getPhaseHandler().getPlayerTurn();
        Player defender = game.getPlayers().get(0);
        fillLibrary(payer, 10);
        fillLibrary(defender, 10);
        addCards("Forest", 2, payer);
        addCard("Ghostly Prison", defender);
        Card creature = addCard(enlist ? "Benalish Faithbonder" : "Rhonas's Stalwart", payer);
        creature.setSickness(false);
        Card helper = enlist ? addCard("Grizzly Bears", payer) : null;
        if (helper != null) {
            helper.setSickness(false);
        }
        AtomicInteger attempts = new AtomicInteger();
        payer.dangerouslySetController(new PlayerControllerAi(game, payer, payer.getLobbyPlayer()) {
            @Override
            public void declareAttackers(Player who, Combat combat) {
                assertTrue(combat.getAttackers().isEmpty());
                assertNotPaid();
                combat.addAttacker(creature, defender);
            }

            @Override
            public List<Card> exertAttackers(List<Card> cards) {
                assertFalse(enlist);
                assertEquals(cards, List.of(creature));
                return cards;
            }

            @Override
            public List<Card> enlistAttackers(List<Card> cards) {
                assertTrue(enlist);
                assertEquals(cards, List.of(creature));
                return cards;
            }

            @Override
            public AttackCostResult payAttackCosts(Player who, Map<Card, Cost> costs) {
                assertNotPaid();
                assertEquals(costs.get(creature).getTotalMana().getGenericCost(), 2);
                return attempts.incrementAndGet() == 1 ? AttackCostResult.DECLINED : AttackCostResult.NOT_HANDLED;
            }

            private void assertNotPaid() {
                assertEquals(creature.getExertedThisTurn(), 0);
                assertFalse(creature.getEnlistedThisCombat());
                if (helper != null) {
                    assertFalse(helper.isTapped());
                }
            }
        });
        playUntilPhase(game, PhaseType.COMBAT_DECLARE_BLOCKERS);
        assertEquals(attempts.get(), 2);
        assertTrue(game.getPhaseHandler().getCombat().getAttackers().contains(creature));
        if (helper == null) {
            assertEquals(creature.getExertedThisTurn(), 1);
        } else {
            assertTrue(creature.getEnlistedThisCombat());
            assertTrue(helper.isTapped());
            assertEquals(creature.getNetPower(), 3); // One enlist trigger, not two.
        }
        assertEquals(payer.getCardsIn(ZoneType.Battlefield).stream().filter(c -> c.isLand() && c.isTapped()).count(), 2L);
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
