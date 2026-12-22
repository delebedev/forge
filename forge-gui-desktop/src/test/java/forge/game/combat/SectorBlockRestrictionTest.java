package forge.game.combat;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;

import org.testng.annotations.Test;

import forge.ai.AITest;
import forge.game.Game;
import forge.game.ability.AbilityUtils;
import forge.game.card.Card;
import forge.game.card.CounterEnumType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

/**
 * Space Beleren's +1 ("Creatures in each sector can be blocked this turn only by creatures in the
 * same sector") outlives Space Beleren, but the sectors do not (702.158b): they are lost once no
 * player controls a permanent or an ability whose source has space sculptor. A creature without a
 * sector is in no sector, so the restriction does not reach it: it can block and be blocked as
 * without the effect.
 */
public class SectorBlockRestrictionTest extends AITest {

    private Game game;
    private Player controller;
    private Player opponent;
    private Card beleren;

    private void setUpWithSectorRestriction() {
        game = initAndCreateGame();
        controller = game.getPlayers().get(1);
        opponent = game.getPlayers().get(0);
        beleren = addCard("Space Beleren", controller);
        beleren.setCounters(CounterEnumType.LOYALTY, 3);
        SpellAbility plusOne = findSAWithPrefix(beleren, "+1");
        assertNotNull(plusOne);
        plusOne.setActivatingPlayer(controller);
        AbilityUtils.resolve(plusOne);
    }

    private Card addCreature(String name, Player p, String sector) {
        Card c = addCard(name, p);
        c.setSickness(false);
        if (sector != null) {
            c.assignSector(sector);
        }
        return c;
    }

    @Test
    public void creaturesInDifferentSectorsCannotBlockEachOther() {
        setUpWithSectorRestriction();
        Card attacker = addCreature("Raging Goblin", controller, "Alpha");
        Card sameSector = addCreature("Runeclaw Bear", opponent, "Alpha");
        Card otherSector = addCreature("Grizzly Bears", opponent, "Beta");

        assertTrue(CombatUtil.canBlock(attacker, sameSector));
        assertFalse(CombatUtil.canBlock(attacker, otherSector));
    }

    @Test
    public void anAttackerWithoutASectorCanBeBlocked() {
        setUpWithSectorRestriction();
        Card blocker = addCreature("Runeclaw Bear", opponent, "Alpha");
        game.getAction().moveToGraveyard(beleren, null);
        Card attacker = addCreature("Raging Goblin", controller, null);
        game.getAction().checkStateEffects(true);
        assertFalse(attacker.hasSector());

        assertTrue(CombatUtil.canBlock(attacker, blocker));
    }

    @Test
    public void aBlockerWithoutASectorCanBlock() {
        setUpWithSectorRestriction();
        Card attacker = addCreature("Raging Goblin", controller, "Alpha");
        game.getAction().moveToGraveyard(beleren, null);
        Card blocker = addCreature("Runeclaw Bear", opponent, null);
        game.getAction().checkStateEffects(true);
        assertFalse(blocker.hasSector());

        assertTrue(CombatUtil.canBlock(attacker, blocker));
    }

    @Test
    public void creaturesWithoutSectorsCanBlockEachOther() {
        setUpWithSectorRestriction();
        game.getAction().moveToGraveyard(beleren, null);
        Card attacker = addCreature("Raging Goblin", controller, null);
        Card blocker = addCreature("Runeclaw Bear", opponent, null);
        game.getAction().checkStateEffects(true);

        assertTrue(CombatUtil.canBlock(attacker, blocker));
    }

    @Test
    public void sectorsAreLostWhenTheLastSpaceSculptorLeaves() {
        setUpWithSectorRestriction();
        Card attacker = addCreature("Raging Goblin", controller, "Alpha");
        Card blocker = addCreature("Runeclaw Bear", opponent, "Beta");
        game.getAction().moveToGraveyard(beleren, null);
        game.getAction().checkStateEffects(true);

        assertFalse(attacker.hasSector());
        assertFalse(blocker.hasSector());
        assertNotEquals(attacker.getView().getSector(), "Alpha");
        assertNotEquals(blocker.getView().getSector(), "Beta");
        assertTrue(CombatUtil.canBlock(attacker, blocker));
    }

    @Test
    public void sectorsEndTheMomentTheLastSpaceSculptorLeaves() {
        setUpWithSectorRestriction();
        Card attacker = addCreature("Raging Goblin", controller, "Alpha");
        Card blocker = addCreature("Runeclaw Bear", opponent, "Beta");
        game.getAction().moveToGraveyard(beleren, null);

        assertFalse(attacker.hasSector());
        assertFalse(blocker.hasSector());
        assertTrue(CombatUtil.canBlock(attacker, blocker));
    }

    @Test
    public void sectorsStayLostWhenTheSpaceSculptorReturns() {
        setUpWithSectorRestriction();
        Card attacker = addCreature("Raging Goblin", controller, "Alpha");
        Card blocker = addCreature("Runeclaw Bear", opponent, "Beta");
        Card returned = game.getAction().moveToGraveyard(beleren, null);
        game.getAction().moveToPlay(returned, controller, null, null);

        assertTrue(game.getAction().spaceSculptorRemains());
        assertFalse(attacker.hasSector());
        assertFalse(blocker.hasSector());
    }

    @Test
    public void sectorsStayWhileASpaceSculptorAbilityIsOnTheStack() {
        setUpWithSectorRestriction();
        Card attacker = addCreature("Raging Goblin", controller, "Alpha");
        SpellAbility minusOne = findSAWithPrefix(beleren, "-1");
        assertNotNull(minusOne);
        minusOne.setActivatingPlayer(controller);
        game.getStack().add(minusOne);
        game.getAction().moveToGraveyard(beleren, null);
        game.getAction().checkStateEffects(true);

        assertTrue(attacker.hasSector());
    }

    @Test
    public void theStateCheckClearsSectorsOnceTheLastSpaceSculptorAbilityLeavesTheStack() {
        setUpWithSectorRestriction();
        Card attacker = addCreature("Raging Goblin", controller, "Alpha");
        SpellAbility minusOne = findSAWithPrefix(beleren, "-1");
        minusOne.setActivatingPlayer(controller);
        game.getStack().add(minusOne);
        game.getAction().moveToGraveyard(beleren, null);
        game.getStack().clear();

        assertFalse(attacker.hasSector());
        assertEquals(attacker.getView().getSector(), "Alpha");
        game.getAction().checkStateEffects(true);
        assertNotEquals(attacker.getView().getSector(), "Alpha");
    }

    @Test
    public void sectorsAreLostWhenOnlyASpaceSculptorSpellIsOnTheStack() {
        setUpWithSectorRestriction();
        Card attacker = addCreature("Raging Goblin", controller, "Alpha");
        SpellAbility cast = addCardToZone("Space Beleren", controller, ZoneType.Hand).getFirstSpellAbility();
        cast.setActivatingPlayer(controller);
        game.getStack().add(cast);
        game.getAction().moveToGraveyard(beleren, null);
        game.getAction().checkStateEffects(true);

        assertTrue(cast.isSpell() && !game.getStack().isEmpty());
        assertFalse(attacker.hasSector());
    }

    @Test
    public void sectorsStayWhileASpaceSculptorRemains() {
        setUpWithSectorRestriction();
        Card attacker = addCreature("Raging Goblin", controller, "Alpha");
        game.getAction().checkStateEffects(true);

        assertTrue(beleren.isInPlay());
        assertTrue(attacker.hasSector());
    }
}
