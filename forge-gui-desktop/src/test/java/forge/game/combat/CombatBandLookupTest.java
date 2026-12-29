package forge.game.combat;

import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotSame;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;

import org.testng.annotations.Test;

import forge.ai.simulation.GameCopier;
import forge.ai.simulation.SimulationTest;
import forge.game.Game;
import forge.game.GameObject;
import forge.game.IEntityMap;
import forge.game.card.Card;
import forge.game.card.CardCopyService;
import forge.game.phase.PhaseType;
import forge.game.player.Player;

public class CombatBandLookupTest extends SimulationTest {
    @Test
    public void addingACopyToAnotherCombatDoesNotRemoveTheRealAttacker() {
        final Game game = initAndCreateGame();
        final Player attacking = game.getPlayers().get(1);
        final Player defending = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.COMBAT_DECLARE_ATTACKERS, attacking);
        final Card attacker = addCard("Grizzly Bears", attacking);
        final Combat real = new Combat(attacking);
        game.getPhaseHandler().setCombat(real);
        real.addAttacker(attacker, defending);

        final Card preview = CardCopyService.getLKICopy(attacker);
        final Combat hypothetical = new Combat(attacking);
        hypothetical.addAttacker(preview, defending);

        assertTrue(hypothetical.isAttacking(preview));
        assertTrue(real.getAttackers().contains(attacker));
        assertTrue(real.isAttacking(attacker));
    }

    @Test
    public void liveBandLookupSurvivesReassignmentCopyAndRemoval() {
        final Game game = initAndCreateGame();
        final Player attacking = game.getPlayers().get(1);
        final Player defending = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.COMBAT_DECLARE_ATTACKERS, attacking);
        final Card first = addCard("Grizzly Bears", attacking);
        final Card second = addCard("Runeclaw Bear", attacking);
        final Combat combat = new Combat(attacking);
        game.getPhaseHandler().setCombat(combat);

        combat.addAttacker(first, defending);
        final AttackingBand oldBand = combat.getBandOfAttacker(first);
        combat.addAttacker(second, defending, oldBand);
        assertSame(combat.getBandOfAttacker(second), oldBand);
        combat.addAttacker(second, defending);
        final AttackingBand newBand = combat.getBandOfAttacker(second);
        assertNotSame(newBand, oldBand);
        assertFalse(oldBand.contains(second));
        assertSame(combat.getDefenderByAttacker(second), defending);

        final Combat withoutSecond = new Combat(combat, new IEntityMap() {
            @Override
            public Game getGame() {
                return game;
            }

            @Override
            public GameObject map(GameObject original) {
                return second.equals(original) ? null : original;
            }
        });
        assertTrue(withoutSecond.isAttacking(first));
        assertFalse(withoutSecond.isAttacking(second));

        final GameCopier copier = new GameCopier(game);
        final Game copy = copier.makeCopy();
        final Combat copiedCombat = copy.getCombat();
        final Card copiedSecond = copier.find(second);
        assertTrue(copiedCombat.isAttacking(copiedSecond));
        assertNotSame(copiedCombat.getBandOfAttacker(copiedSecond), newBand);
        assertTrue(copiedCombat.getBandOfAttacker(copiedSecond).contains(copiedSecond));

        final Card lki = CardCopyService.getLKICopy(second);
        combat.removeFromCombat(second);
        assertFalse(combat.isAttacking(second));
        assertSame(combat.getBandOfAttacker(lki), newBand);
        assertSame(combat.getBandOfAttacker(first), oldBand);

        combat.endCombat();
        assertFalse(combat.isAttacking(first));
        assertNull(combat.getBandOfAttacker(first));
    }
}
