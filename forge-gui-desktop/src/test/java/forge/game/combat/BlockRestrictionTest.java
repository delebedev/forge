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

/** Each creature answers for its own block restriction; {@link CombatUtil#validateBlockRestrictions} reports the first. */
public class BlockRestrictionTest extends AITest {

    private Player defending;
    private Combat combat;

    @BeforeMethod
    public void setUp() {
        Game game = initAndCreateGame();
        Player attacking = game.getPlayers().get(1);
        defending = game.getPlayers().get(0);
        combat = new Combat(attacking);
    }

    @Test
    public void eachCreatureThatCantBlockAloneIsReported() {
        Card flunkies = addCard("Mogg Flunkies", defending);
        Card bears = addCard("Grizzly Bears", defending);

        assertNotNull(CombatUtil.validateBlockRestriction(flunkies, List.of(flunkies)));
        assertNull(CombatUtil.validateBlockRestriction(bears, List.of(bears)));
        assertNull(CombatUtil.validateBlockRestriction(flunkies, List.of(flunkies, bears)));
    }

    @Test
    public void everyCreatureThatNeedsOthersIsReported() {
        Card conscripts = addCard("Orcish Conscripts", defending);
        Card okk = addCard("Okk", defending);
        Card bears = addCard("Grizzly Bears", defending);
        List<Card> two = List.of(okk, conscripts);
        List<Card> three = List.of(okk, conscripts, bears);

        assertNotNull(CombatUtil.validateBlockRestriction(conscripts, two));
        assertNotNull(CombatUtil.validateBlockRestriction(okk, two));
        assertEquals(CombatUtil.validateBlockRestrictions(combat, defending, two), CombatUtil.validateBlockRestriction(okk, two));

        assertNull(CombatUtil.validateBlockRestriction(conscripts, three));
        assertNotNull(CombatUtil.validateBlockRestriction(okk, three));
        assertNull(CombatUtil.validateBlockRestriction(okk, List.of(okk, addCard("Colossal Dreadmaw", defending))));
    }

    @Test
    public void theLimitOnBlockersIsNotACreaturesRestriction() {
        addCard("Silent Arbiter", defending);
        Card lions = addCard("Savannah Lions", defending);
        Card bears = addCard("Grizzly Bears", defending);
        List<Card> both = List.of(lions, bears);

        assertNull(CombatUtil.validateBlockRestriction(lions, both));
        assertNull(CombatUtil.validateBlockRestriction(bears, both));
        assertNotNull(CombatUtil.validateBlockRestrictions(combat, defending, both));
    }
}
