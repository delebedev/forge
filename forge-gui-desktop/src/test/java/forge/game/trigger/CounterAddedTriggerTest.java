package forge.game.trigger;

import forge.ai.AITest;
import forge.game.Game;
import forge.game.ability.AbilityFactory;
import forge.game.ability.AbilityKey;
import forge.game.ability.AbilityUtils;
import forge.game.card.Card;
import forge.game.card.CounterEnumType;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.spellability.SpellAbilityStackInstance;
import forge.game.zone.ZoneType;
import org.testng.AssertJUnit;
import org.testng.annotations.Test;

/**
 * Putting N counters is N "a counter is put" events and one "one or more counters are put" event.
 * The per-counter events only matter to triggers that can see them, so adding counters must not cost
 * work per counter when no such trigger exists.
 */
public class CounterAddedTriggerTest extends AITest {

    /** Puts {@code amount} +1/+1 counters on target with the stack frozen; returns how many trigger events waited. */
    private static int putCounters(Game game, Card host, Card target, int amount) {
        SpellAbility sa = AbilityFactory.getAbility("DB$ PutCounter | ValidTgts$ Creature | CounterType$ P1P1 | CounterNum$ " + amount, host);
        sa.setActivatingPlayer(host.getController());
        sa.getTargets().add(target);
        game.getStack().freezeStack(null);
        int mark = game.getTriggerHandler().getWaitingTriggerCount();
        AbilityUtils.resolve(sa);
        int waited = game.getTriggerHandler().getWaitingTriggerCount() - mark;
        game.getStack().unfreezeStack();
        game.getAction().checkStateEffects(true);
        game.getStack().addAllTriggeredAbilitiesToStack();
        return waited;
    }

    private static int triggersFrom(Game game, String name) {
        int n = 0;
        for (SpellAbilityStackInstance si : game.getStack()) {
            if (si.getSourceCard().getName().equals(name)) {
                n++;
            }
        }
        return n;
    }

    private Game setUp() {
        Game game = initAndCreateGame();
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, game.getPlayers().get(0));
        return game;
    }

    @Test
    public void perCounterTriggerFiresForEachCounter() {
        Game game = setUp();
        Player p = game.getPlayers().get(0);
        Card mage = addCard("Fathom Mage", p);
        addCard("Simic Ascendancy", p);
        game.getAction().checkStateEffects(true);

        putCounters(game, mage, mage, 3);

        AssertJUnit.assertEquals(3, mage.getCounters(CounterEnumType.P1P1));
        AssertJUnit.assertEquals(3, triggersFrom(game, "Fathom Mage"));
        AssertJUnit.assertEquals(1, triggersFrom(game, "Simic Ascendancy"));
    }

    @Test
    public void nthCounterTriggerFiresOnceWhenABatchPassesIt() {
        Game game = setUp();
        Player p = game.getPlayers().get(0);
        Card shangChi = addCard("Shang-Chi and the Ten Rings", p);
        game.getAction().checkStateEffects(true);

        putCounters(game, shangChi, shangChi, 9);
        AssertJUnit.assertEquals(0, triggersFrom(game, "Shang-Chi and the Ten Rings"));

        putCounters(game, shangChi, shangChi, 5);
        AssertJUnit.assertEquals(14, shangChi.getCounters(CounterEnumType.P1P1));
        AssertJUnit.assertEquals(1, triggersFrom(game, "Shang-Chi and the Ten Rings"));
    }

    @Test
    public void sagaEnteringWithItsLoreCounterTriggersChapterOne() {
        Game game = setUp();
        Player p = game.getPlayers().get(0);
        // the chapter trigger is not active until the Saga is on the battlefield
        Card saga = addCardToZone("The Eldest Reborn", p, ZoneType.Hand);
        game.getAction().checkStateEffects(true);

        game.getAction().moveToPlay(saga, null, AbilityKey.newMap());
        game.getAction().checkStateEffects(true);
        game.getStack().addAllTriggeredAbilitiesToStack();

        Card onBattlefield = game.getCardState(saga);
        AssertJUnit.assertEquals(1, onBattlefield.getCounters(CounterEnumType.LORE));
        AssertJUnit.assertEquals(1, triggersFrom(game, "The Eldest Reborn"));
    }

    @Test
    public void triggerEnteringAfterSeesCountersAnEarlierPermanentEntersWith() {
        enterTogether(true);
    }

    @Test
    public void triggerEnteringBeforeSeesCountersALaterPermanentEntersWith() {
        enterTogether(false);
    }

    /** Returns Hardened Bonds and Spike Feeder to the battlefield together, in graveyard order. */
    private void enterTogether(boolean feederFirst) {
        Game game = setUp();
        Player p = game.getPlayers().get(0);
        // the trigger is not active before it enters
        String[] order = feederFirst ? new String[] {"Spike Feeder", "Hardened Bonds"} : new String[] {"Hardened Bonds", "Spike Feeder"};
        for (String name : order) {
            addCardToZone(name, p, ZoneType.Graveyard);
        }
        Card host = addCard("Forest", p);
        game.getAction().checkStateEffects(true);

        SpellAbility sa = AbilityFactory.getAbility("DB$ ChangeZoneAll | ChangeType$ Card.YouOwn | Origin$ Graveyard | Destination$ Battlefield", host);
        sa.setActivatingPlayer(p);
        game.getStack().freezeStack(null);
        AbilityUtils.resolve(sa);
        game.getStack().unfreezeStack();
        game.getAction().checkStateEffects(true);
        game.getStack().addAllTriggeredAbilitiesToStack();

        AssertJUnit.assertEquals(1, triggersFrom(game, "Hardened Bonds"));
    }

    @Test
    public void countersNoTriggerCanSeeCostNoPerCounterWork() {
        Game game = setUp();
        Player p = game.getPlayers().get(0);
        // listens for counters on itself only, and for one or more counters on any creature
        addCard("Fathom Mage", p);
        addCard("Simic Ascendancy", p);
        Card few = addCard("Grizzly Bears", p);
        Card many = addCard("Grizzly Bears", p);
        game.getAction().checkStateEffects(true);

        int waitedFew = putCounters(game, few, few, 2);
        int waitedMany = putCounters(game, many, many, 1000);

        AssertJUnit.assertEquals(1000, many.getCounters(CounterEnumType.P1P1));
        AssertJUnit.assertEquals("events waiting must not grow with the counters put", waitedFew, waitedMany);
        AssertJUnit.assertEquals(0, triggersFrom(game, "Fathom Mage"));
        AssertJUnit.assertEquals(2, triggersFrom(game, "Simic Ascendancy"));
    }
}
