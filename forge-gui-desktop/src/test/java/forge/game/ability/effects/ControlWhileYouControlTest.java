package forge.game.ability.effects;

import forge.ai.AITest;
import forge.game.Game;
import forge.game.ability.AbilityUtils;
import forge.game.card.Card;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.trigger.Trigger;
import forge.game.zone.ZoneType;
import org.testng.AssertJUnit;
import org.testng.annotations.Test;

/**
 * Roil Elemental gains control of a creature "for as long as you control Roil Elemental". Losing the Elemental
 * ends that effect, and the creature it ends for may be the Elemental itself, or one that holds the Elemental.
 */
public class ControlWhileYouControlTest extends AITest {

    private Game game;
    private Player p;
    private Player o;

    private void startGame() {
        game = initAndCreateGame();
        p = game.getPlayers().get(0);
        o = game.getPlayers().get(1);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, p);
    }

    /** Resolves the Elemental's landfall trigger with this target. */
    private void landfall(Card elemental, Card target) {
        for (Trigger trigger : elemental.getTriggers()) {
            SpellAbility sa = trigger.ensureAbility().copy(elemental.getController());
            sa.getTargets().add(target);
            AbilityUtils.resolve(sa);
        }
        game.getAction().checkStateEffects(true);
    }

    private void threaten(Player caster, Card target) {
        SpellAbility sa = addCardToZone("Threaten", caster, ZoneType.Hand).getFirstSpellAbility();
        sa.setActivatingPlayer(caster);
        sa.getTargets().add(target);
        AbilityUtils.resolve(sa);
        game.getAction().checkStateEffects(true);
    }

    private void assertControlledBy(Player controller, Card c) {
        AssertJUnit.assertEquals(controller, c.getController());
        for (Player player : game.getPlayers()) {
            int copies = 0;
            for (Card inPlay : player.getZone(ZoneType.Battlefield).getCards()) {
                if (inPlay.equals(c)) {
                    copies++;
                }
            }
            AssertJUnit.assertEquals(c + " on the battlefield of " + player, player.equals(controller) ? 1 : 0, copies);
        }
        AssertJUnit.assertEquals(controller, game.getZoneOf(c).getPlayer());
    }

    /** Zidane, Tantalus Thief makes a Treasure each time an opponent gains control of a permanent from its controller. */
    private void assertControlChangeTriggers(int expected) {
        game.getStack().addAllTriggeredAbilitiesToStack();
        AssertJUnit.assertEquals(expected, game.getStack().size());
    }

    @Test(timeOut = 60000)
    public void elementalThatTargetedItselfCanBeTakenAndComesBack() {
        startGame();
        addCard("Zidane, Tantalus Thief", p);
        Card own = addCard("Roil Elemental", p);
        Card taker = addCard("Roil Elemental", o);
        landfall(own, own);
        assertControlledBy(p, own);

        landfall(taker, own);

        assertControlledBy(o, own);
        assertControlChangeTriggers(1);

        game.getAction().destroy(taker, null, false, null);
        game.getAction().checkStateEffects(true);
        assertControlledBy(p, own);
    }

    @Test(timeOut = 60000)
    public void elementalsHoldingEachOtherCanBeTaken() {
        startGame();
        addCard("Zidane, Tantalus Thief", p);
        Card own = addCard("Roil Elemental", p);
        Card stolen = addCard("Roil Elemental", o);
        Card taker = addCard("Roil Elemental", o);
        landfall(own, stolen);
        landfall(stolen, own);
        assertControlledBy(p, own);
        assertControlledBy(p, stolen);

        landfall(taker, own);

        // p no longer controls the Elemental that held the stolen one, so that one goes home as well
        assertControlledBy(o, own);
        assertControlledBy(o, stolen);
        assertControlChangeTriggers(2);
    }

    @Test(timeOut = 60000)
    public void creatureComesBackWhenItsTakerLosesTheElemental() {
        startGame();
        Card elemental = addCard("Roil Elemental", p);
        Card bears = addCard("Grizzly Bears", o);
        landfall(elemental, bears);
        assertControlledBy(p, bears);

        threaten(o, elemental);

        assertControlledBy(o, elemental);
        assertControlledBy(o, bears);

        // the effect has ended for good: getting the Elemental back does not take the creature again
        game.getEndOfTurn().executeUntil();
        game.getAction().checkStateEffects(true);
        assertControlledBy(p, elemental);
        assertControlledBy(o, bears);
    }

    @Test(timeOut = 60000)
    public void ordinaryControlChangeMovesTheCreatureAndTriggersOnce() {
        startGame();
        addCard("Zidane, Tantalus Thief", p);
        Card bears = addCard("Grizzly Bears", p);

        threaten(o, bears);

        assertControlledBy(o, bears);
        assertControlChangeTriggers(1);
    }
}
