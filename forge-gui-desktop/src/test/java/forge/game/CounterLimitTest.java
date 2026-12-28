package forge.game;

import forge.ai.AITest;
import forge.game.ability.AbilityFactory;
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

/** A permanent or player holds at most {@link CounterLimit#MAX} counters of one kind, and play goes on. */
public class CounterLimitTest extends AITest {

    private Game setUp() {
        Game game = initAndCreateGame();
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, game.getPlayers().get(0));
        return game;
    }

    private static void resolve(Card host, String script, Card target) {
        SpellAbility sa = AbilityFactory.getAbility(script, host);
        sa.setActivatingPlayer(host.getController());
        if (target != null) {
            sa.getTargets().add(target);
        }
        AbilityUtils.resolve(sa);
    }

    private static void put(Card target, int amount) {
        resolve(target, "DB$ PutCounter | ValidTgts$ Creature | CounterType$ P1P1 | CounterNum$ " + amount, target);
    }

    private static void doubleCounters(Card target) {
        resolve(target, "DB$ MultiplyCounter | ValidTgts$ Creature | CounterType$ P1P1", target);
    }

    private static void giveEnergy(Card host, int amount) {
        resolve(host, "DB$ PutCounter | Defined$ You | CounterType$ ENERGY | CounterNum$ " + amount, null);
    }

    /** The first target gives its +1/+1 counters to the second. */
    private static void moveAll(Card from, Card to) {
        SpellAbility sa = AbilityFactory.getAbility("DB$ MoveCounter | ValidTgts$ Creature | TargetMin$ 2 | TargetMax$ 2"
                + " | CounterType$ P1P1 | CounterNum$ All", from);
        sa.setActivatingPlayer(from.getController());
        sa.getTargets().add(from);
        sa.getTargets().add(to);
        AbilityUtils.resolve(sa);
    }

    private static int count(Card card) {
        return card.getCounters(CounterEnumType.P1P1);
    }

    /** Triggers from {@code name} that putting {@code amount} counters on target leaves on the stack. */
    private static int triggersAfterPut(Game game, String name, Card target, int amount) {
        game.getStack().clear();
        game.getStack().freezeStack(null);
        put(target, amount);
        game.getStack().unfreezeStack();
        game.getStack().addAllTriggeredAbilitiesToStack();
        int n = 0;
        for (SpellAbilityStackInstance si : game.getStack()) {
            if (si.getSourceCard().getName().equals(name)) {
                n++;
            }
        }
        return n;
    }

    @Test
    public void cardCountersStopAtTheLimit() {
        Game game = setUp();
        Card hydra = addCard("Mossborn Hydra", game.getPlayers().get(0));

        put(hydra, CounterLimit.MAX - 2);
        AssertJUnit.assertEquals(CounterLimit.MAX - 2, count(hydra));
        put(hydra, 2);
        AssertJUnit.assertEquals(CounterLimit.MAX, count(hydra));
        put(hydra, 5);
        AssertJUnit.assertEquals(CounterLimit.MAX, count(hydra));

        hydra.subtractCounter(CounterEnumType.P1P1, 3, null);
        AssertJUnit.assertEquals(CounterLimit.MAX - 3, count(hydra));
        put(hydra, 5);
        AssertJUnit.assertEquals(CounterLimit.MAX, count(hydra));
    }

    @Test
    public void doublingAndHugeAmountsStopAtTheLimit() {
        Game game = setUp();
        Card hydra = addCard("Mossborn Hydra", game.getPlayers().get(0));

        put(hydra, 6000);
        doubleCounters(hydra);
        AssertJUnit.assertEquals(CounterLimit.MAX, count(hydra));
        doubleCounters(hydra);
        AssertJUnit.assertEquals(CounterLimit.MAX, count(hydra));

        put(hydra, Integer.MAX_VALUE);
        AssertJUnit.assertEquals(CounterLimit.MAX, count(hydra));
    }

    @Test
    public void stackedDoublingReplacementsDoNotOverflow() {
        Game game = setUp();
        Player p = game.getPlayers().get(0);
        Card bears = addCard("Grizzly Bears", p);
        for (int i = 0; i < 32; i++) {
            game.getAction().moveToPlay(addCardToZone("Doubling Season", p, ZoneType.Hand), null, null);
        }
        game.getAction().checkStateEffects(true);

        put(bears, 1);
        AssertJUnit.assertEquals(CounterLimit.MAX, count(bears));
    }

    @Test
    public void triggersSeeOnlyTheCountersThatFit() {
        Game game = setUp();
        Player p = game.getPlayers().get(0);
        Card mage = addCard("Fathom Mage", p);
        game.getAction().checkStateEffects(true);

        // set, not put: putting them would queue a trigger for each counter
        mage.setCounters(CounterEnumType.P1P1, CounterLimit.MAX - 2);
        AssertJUnit.assertEquals(2, triggersAfterPut(game, "Fathom Mage", mage, 5));
        AssertJUnit.assertEquals(CounterLimit.MAX, count(mage));
        AssertJUnit.assertEquals(0, triggersAfterPut(game, "Fathom Mage", mage, 5));
        AssertJUnit.assertEquals(CounterLimit.MAX, count(mage));
    }

    @Test
    public void playerCountersStopAtTheLimit() {
        Game game = setUp();
        Player p = game.getPlayers().get(0);
        Card host = addCard("Mossborn Hydra", p);

        giveEnergy(host, CounterLimit.MAX - 2);
        AssertJUnit.assertEquals(CounterLimit.MAX - 2, p.getCounters(CounterEnumType.ENERGY));
        giveEnergy(host, 2);
        AssertJUnit.assertEquals(CounterLimit.MAX, p.getCounters(CounterEnumType.ENERGY));
        giveEnergy(host, Integer.MAX_VALUE);
        AssertJUnit.assertEquals(CounterLimit.MAX, p.getCounters(CounterEnumType.ENERGY));

        p.subtractCounter(CounterEnumType.ENERGY, 4, p);
        AssertJUnit.assertEquals(CounterLimit.MAX - 4, p.getCounters(CounterEnumType.ENERGY));
    }

    @Test
    public void movingLeavesOnTheSourceWhatDoesNotFit() {
        Game game = setUp();
        Player p = game.getPlayers().get(0);
        Card from = addCard("Grizzly Bears", p);
        Card to = addCard("Grizzly Bears", p);
        game.getAction().checkStateEffects(true);
        put(from, 5000);
        put(to, 9000);

        moveAll(from, to);
        AssertJUnit.assertEquals(CounterLimit.MAX, count(to));
        AssertJUnit.assertEquals(5000 - (CounterLimit.MAX - 9000), count(from));

        moveAll(from, to);
        AssertJUnit.assertEquals(5000 - (CounterLimit.MAX - 9000), count(from));
    }

    @Test
    public void settingCountersStopsAtTheLimit() {
        Game game = setUp();
        Player p = game.getPlayers().get(0);
        Card hydra = addCard("Mossborn Hydra", p);

        hydra.setCounters(CounterEnumType.P1P1, CounterLimit.MAX + 1);
        AssertJUnit.assertEquals(CounterLimit.MAX, count(hydra));
        p.setCounters(CounterEnumType.ENERGY, CounterLimit.MAX + 1, p, false);
        AssertJUnit.assertEquals(CounterLimit.MAX, p.getCounters(CounterEnumType.ENERGY));
    }
}
