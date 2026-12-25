package forge.game.ability.effects;

import com.google.common.eventbus.Subscribe;
import forge.ai.AITest;
import forge.ai.PlayerControllerAi;
import forge.game.Game;
import forge.game.PlanarDice;
import forge.game.ability.AbilityUtils;
import forge.game.ability.ApiType;
import forge.game.ability.effects.RollDiceEffect.DieRollResult;
import forge.game.card.Card;
import forge.game.cost.Cost;
import forge.game.event.GameEventDieResult;
import forge.game.event.GameEventRollDie;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.staticability.StaticAbility;
import forge.game.zone.ZoneType;
import forge.util.MyRandom;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

/** Every die rolled reports its final result once, in the order the dice were rolled. */
public class DieResultEventTest extends AITest {

    public static final class Recorder {
        private final List<Integer> thrown = new ArrayList<>();
        private final List<GameEventDieResult> results = new ArrayList<>();

        @Subscribe
        public void thrown(final GameEventRollDie event) {
            thrown.add(event.result());
        }

        @Subscribe
        public void result(final GameEventDieResult event) {
            results.add(event);
        }
    }

    /** Rerolls the lowest die once, with the first card that offers it. */
    private static final class RerollsOnce extends PlayerControllerAi {
        private boolean done;

        RerollsOnce(final Game game, final Player player) {
            super(game, player, player.getLobbyPlayer());
        }

        @Override
        public StaticAbility chooseAbilityToModifyWith(final List<StaticAbility> abilities, final String message) {
            return done ? null : abilities.get(0);
        }

        @Override
        public List<DieRollResult> chooseDiceToReroll(final List<DieRollResult> rolls, final int min, final int max) {
            return List.of(rolls.get(0));
        }

        @Override
        public boolean payCostDuringRoll(final Cost cost, final SpellAbility sa) {
            done = true;
            return true;
        }
    }

    private Game game;
    private Player you;
    private Recorder recorder;

    @BeforeMethod
    public void startGame() {
        game = initAndCreateGame();
        you = game.getPlayers().get(1);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, you);
        recorder = new Recorder();
        game.subscribeToEvents(recorder);
    }

    /** Resolves the card's roll with a random stream whose first two dice come up high, then low. */
    private SpellAbility roll(final Card card, final int sides) {
        for (final SpellAbility sa : card.getSpellAbilities()) {
            if (sa.getApi() == ApiType.RollDice) {
                sa.setActivatingPlayer(you);
                long seed = 0;
                Random probe = new Random(seed);
                while (probe.nextInt(sides) <= probe.nextInt(sides)) {
                    probe = new Random(++seed);
                }
                MyRandom.setRandom(new Random(seed));
                AbilityUtils.resolve(sa);
                return sa;
            }
        }
        throw new AssertionError(card + " rolls no dice");
    }

    private void assertDie(final GameEventDieResult die, final SpellAbility source, final int sides, final int natural, final int result, final boolean ignored) {
        assertEquals(die.roller(), you.getView());
        assertEquals(die.sa(), source.getView());
        assertEquals(die.sides(), sides);
        assertEquals(die.naturalResult(), natural);
        assertEquals(die.result(), result);
        assertEquals(die.ignored(), ignored);
    }

    @Test
    public void aPlainRollReportsTheNumberThrown() {
        final SpellAbility source = roll(addCard("Pippa, Duchess of Dice", you), 6);

        assertEquals(recorder.results.size(), 1);
        final int thrown = recorder.thrown.get(0);
        assertDie(recorder.results.get(0), source, 6, thrown, thrown, false);
    }

    @Test
    public void aModifierChangesOnlyTheResult() {
        addCardToZone("Island", you, ZoneType.Hand);
        addCardToZone("Island", you, ZoneType.Hand);
        final SpellAbility source = roll(addCardToZone("Diviner's Portent", you, ZoneType.Graveyard), 20);

        assertEquals(recorder.results.size(), 1);
        final int thrown = recorder.thrown.get(0);
        assertDie(recorder.results.get(0), source, 20, thrown, thrown + 2, false);
    }

    @Test
    public void anIgnoredDieIsReportedAsIgnored() {
        final SpellAbility source = roll(addCardToZone("Berserker's Frenzy", you, ZoneType.Graveyard), 20);

        final List<Integer> thrown = recorder.thrown;
        assertTrue(thrown.get(0) > thrown.get(1));
        assertEquals(recorder.results.size(), 2);
        assertDie(recorder.results.get(0), source, 20, thrown.get(0), thrown.get(0), false);
        assertDie(recorder.results.get(1), source, 20, thrown.get(1), thrown.get(1), true);
    }

    @Test
    public void twoDiceAreReportedInTheOrderRolled() {
        final SpellAbility source = roll(addCardToZone("Pair o' Dice Lost", you, ZoneType.Graveyard), 6);

        final List<Integer> thrown = recorder.thrown;
        assertTrue(thrown.get(0) > thrown.get(1));
        assertEquals(recorder.results.size(), 2);
        assertDie(recorder.results.get(0), source, 6, thrown.get(0), thrown.get(0), false);
        assertDie(recorder.results.get(1), source, 6, thrown.get(1), thrown.get(1), false);
    }

    @Test
    public void aRerolledDieReportsOnlyItsNewNumber() {
        addCard("Wall of Fortune", you);
        you.dangerouslySetController(new RerollsOnce(game, you));
        final SpellAbility source = roll(addCardToZone("Pair o' Dice Lost", you, ZoneType.Graveyard), 6);

        // The second die was the lower one, so it is the one rerolled.
        final List<Integer> thrown = recorder.thrown;
        assertEquals(thrown.size(), 3);
        assertEquals(recorder.results.size(), 2);
        assertDie(recorder.results.get(0), source, 6, thrown.get(0), thrown.get(0), false);
        assertDie(recorder.results.get(1), source, 6, thrown.get(2), thrown.get(2), false);
    }

    @Test
    public void aRollTheRulesAskForHasNoSource() {
        RollDiceEffect.rollDiceForPlayerToVisitAttractions(you);

        assertEquals(recorder.results.size(), 1);
        assertEquals(recorder.results.get(0).sa(), null);
        assertFalse(recorder.results.get(0).ignored());
    }

    @Test
    public void aPlanarDieHasNoNumberToReport() {
        PlanarDice.roll(you, null);

        assertEquals(recorder.thrown.size(), 1);
        assertEquals(recorder.results, Collections.emptyList());
    }
}
