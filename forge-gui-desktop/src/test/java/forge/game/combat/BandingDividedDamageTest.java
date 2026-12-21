package forge.game.combat;

import java.util.Map;

import org.testng.AssertJUnit;
import org.testng.annotations.Test;

import forge.ai.AITest;
import forge.ai.PlayerControllerAi;
import forge.game.Game;
import forge.game.GameEntity;
import forge.game.card.Card;
import forge.game.phase.PhaseType;
import forge.game.player.DelayedReveal;
import forge.game.player.Player;
import forge.game.player.PlayerActionConfirmMode;
import forge.game.spellability.SpellAbility;
import forge.util.collect.FCollectionView;

/** A blocker that may divide its combat damage, such as Butcher Orgg, deals damage without stopping the game. */
public class BandingDividedDamageTest extends AITest {

    private Game game;
    private Player attacking;
    private Player defending;

    private void setUp() {
        game = initAndCreateGame();
        attacking = game.getPlayers().get(1);
        defending = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.COMBAT_DECLARE_BLOCKERS, attacking);
    }

    private Combat block(Card attacker, Card blocker) {
        attacker.setSickness(false);
        game.getAction().checkStateEffects(true);
        Combat combat = new Combat(attacking);
        game.getPhaseHandler().setCombat(combat);
        combat.addAttacker(attacker, defending);
        combat.addBlocker(attacker, blocker);
        combat.orderBlockersForDamageAssignment();
        combat.orderAttackersForDamageAssignment();
        return combat;
    }

    @Test
    public void testAiBlockerKeepsUsualAssignment() {
        setUp();
        Card bears = addCard("Grizzly Bears", attacking);
        Card orgg = addCard("Butcher Orgg", defending);
        Combat combat = block(bears, orgg);

        combat.assignCombatDamage(false);

        AssertJUnit.assertEquals(Integer.valueOf(6), bears.getAssignedDamageMap().get(orgg));
    }

    @Test
    public void testAttackingAiSplitsDividedDamageAmongBandingCreatures() {
        setUp();
        // The blocker's controller divides its damage; its creatures form a band, so the attacking player assigns it.
        defending.dangerouslySetController(new PlayerControllerAi(game, defending, defending.getLobbyPlayer()) {
            @Override
            public boolean confirmStaticApplication(Card hostCard, PlayerActionConfirmMode mode, String message, String logic) {
                return true;
            }

            @Override
            public <T extends GameEntity> T chooseSingleEntityForEffect(FCollectionView<T> optionList, DelayedReveal delayedReveal,
                    SpellAbility sa, String title, boolean isOptional, Player relatedPlayer, Map<String, Object> params) {
                return optionList.getFirst();
            }
        });
        Card bears = addCard("Grizzly Bears", attacking);
        Card orgg = addCard("Butcher Orgg", defending);
        Card hero = addCard("Benalish Hero", defending);
        Combat combat = block(bears, orgg);

        combat.assignCombatDamage(false);

        AssertJUnit.assertEquals(6, orgg.getAssignedDamageMap().getOrDefault(orgg, 0) + hero.getAssignedDamageMap().getOrDefault(orgg, 0));
    }
}
