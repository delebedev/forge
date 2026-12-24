package forge.game.combat;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;

import java.util.List;

import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import forge.ai.AITest;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.player.Player;

/** Each creature answers for its own block requirement; {@link CombatUtil#validateBlocks} reports the first. */
public class BlockRequirementsTest extends AITest {

    private Game game;
    private Player attacking;
    private Player defending;
    private Combat combat;

    @BeforeMethod
    public void setUp() {
        game = initAndCreateGame();
        attacking = game.getPlayers().get(1);
        defending = game.getPlayers().get(0);
        combat = new Combat(attacking);
    }

    private Card attack(String name) {
        Card attacker = addCard(name, attacking);
        combat.addAttacker(attacker, defending);
        return attacker;
    }

    private String requirement(Card creature) {
        return CombatUtil.validateBlockRequirements(combat, defending, List.of(creature));
    }

    @Test
    public void everyCreatureALureBindsIsReported() {
        Card lured = attack("Grizzly Bears");
        addCard("Lure", attacking).attachToEntity(lured, null);
        Card first = addCard("Savannah Lions", defending);
        Card second = addCard("Hill Giant", defending);
        game.getAction().checkStateEffects(true);

        assertNotNull(requirement(first));
        assertNotNull(requirement(second));
        assertEquals(CombatUtil.validateBlocks(combat, defending), requirement(first));

        combat.addBlocker(lured, first);
        assertNull(requirement(first));
        assertEquals(CombatUtil.validateBlocks(combat, defending), requirement(second));

        combat.addBlocker(lured, second);
        assertNull(CombatUtil.validateBlocks(combat, defending));
    }

    @Test
    public void onlyTheCreatureThatBlocksEachCombatIsReported() {
        Card attacker = attack("Grizzly Bears");
        Card lions = addCard("Savannah Lions", defending);
        Card screen = addCard("Razorgrass Screen", defending);

        assertNull(requirement(lions));
        assertNotNull(requirement(screen));

        combat.addBlocker(attacker, screen);
        assertNull(requirement(screen));
    }

    @Test
    public void tooFewBlockersIsNotACreaturesRequirement() {
        Card menace = attack("Boggart Brute");
        Card lions = addCard("Savannah Lions", defending);
        addCard("Hill Giant", defending);
        combat.addBlocker(menace, lions);

        assertNull(requirement(lions));
        assertNotNull(CombatUtil.validateBlocks(combat, defending));
    }
}
