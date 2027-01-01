package forge.game.ability.effects;

import com.google.common.eventbus.Subscribe;
import forge.ai.AITest;
import forge.ai.PlayerControllerAi;
import forge.game.Game;
import forge.game.PlanarDice;
import forge.game.ability.AbilityFactory;
import forge.game.ability.AbilityUtils;
import forge.game.ability.ApiType;
import forge.game.ability.effects.RollDiceEffect.DieRollResult;
import forge.game.card.Card;
import forge.game.event.GameEventDieResult;
import forge.game.event.GameEventRollDie;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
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
        final List<GameEventDieResult> results = new ArrayList<>();

        @Subscribe
        public void thrown(final GameEventRollDie event) {
            thrown.add(event.result());
        }

        @Subscribe
        public void result(final GameEventDieResult event) {
            results.add(event);
        }
    }

    /** Swaps the first die with the power of the card that offers it. */
    private static final class SwapsPower extends PlayerControllerAi {
        SwapsPower(final Game game, final Player player) {
            super(game, player, player.getLobbyPlayer());
        }

        @Override
        public DieRollResult chooseRollToSwap(final List<DieRollResult> rolls) {
            return rolls.get(0);
        }

        @Override
        public String chooseRollSwapValue(final List<String> swapChoices, final Integer currentResult, final int power, final int toughness) {
            return swapChoices.get(0);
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

    private SpellAbility roll(final Card card, final int sides) {
        for (final SpellAbility sa : card.getSpellAbilities()) {
            if (sa.getApi() == ApiType.RollDice) {
                return roll(sa, sides);
            }
        }
        throw new AssertionError(card + " rolls no dice");
    }

    /** Resolves the ability with a random stream whose first two dice come up high, then low. */
    private SpellAbility roll(final SpellAbility sa, final int sides) {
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
        you.dangerouslySetController(new StoredDiceTest.Rerolls(game, you));
        final SpellAbility source = roll(addCardToZone("Pair o' Dice Lost", you, ZoneType.Graveyard), 6);

        // The second die was the lower one, so it is the one rerolled.
        final List<Integer> thrown = recorder.thrown;
        assertEquals(thrown.size(), 3);
        assertEquals(recorder.results.size(), 2);
        assertDie(recorder.results.get(0), source, 6, thrown.get(0), thrown.get(0), false);
        assertDie(recorder.results.get(1), source, 6, thrown.get(2), thrown.get(2), false);
    }

    @Test
    public void aDieAnotherPlayerRerollsIsTheirs() {
        final Player opponent = game.getPlayers().get(0);
        addCard("Pippa, Duchess of Dice", you).setSickness(false);
        you.dangerouslySetController(new StoredDiceTest.Rerolls(game, you));
        RollDiceEffect.rollDiceForPlayer(null, opponent, 1, 6);

        assertEquals(recorder.results.size(), 1);
        assertEquals(recorder.results.get(0).roller(), you.getView());
        assertEquals(recorder.results.get(0).result(), (int) recorder.thrown.get(1));
    }

    @Test
    public void aSwappedResultKeepsTheNumberThrown() {
        final Card whacker = addCard("Vedalken Squirrel-Whacker", you);
        whacker.addNewPT(9, 9, game.getNextTimestamp(), 0);
        you.dangerouslySetController(new SwapsPower(game, you));
        final SpellAbility source = roll(addCard("Pippa, Duchess of Dice", you), 6);

        assertEquals(recorder.results.size(), 1);
        assertDie(recorder.results.get(0), source, 6, recorder.thrown.get(0), 9, false);
    }

    @Test
    public void theDieUseHighestRollDropsIsIgnored() {
        final Card card = addCard("Island", you);
        final SpellAbility source = roll(AbilityFactory.getAbility("DB$ RollDice | Sides$ 20 | Amount$ 2 | UseHighestRoll$ True", card), 20);

        final List<Integer> thrown = recorder.thrown;
        assertEquals(recorder.results.size(), 2);
        assertDie(recorder.results.get(0), source, 20, thrown.get(0), thrown.get(0), false);
        assertDie(recorder.results.get(1), source, 20, thrown.get(1), thrown.get(1), true);
    }

    @Test
    public void aSubAbilitysRollNamesTheRoot() {
        final Card card = addCard("Island", you);
        card.setSVar("Roll", "DB$ RollDice | Sides$ 6");
        final SpellAbility root = roll(AbilityFactory.getAbility("DB$ GainLife | LifeAmount$ 1 | SubAbility$ Roll", card), 6);

        assertEquals(recorder.results.size(), 1);
        assertEquals(root.getSubAbility().getApi(), ApiType.RollDice);
        assertEquals(recorder.results.get(0).sa().getId(), root.getId());
    }

    @Test
    public void theResultComesBeforeTriggersForRolling() {
        addCard("Brazen Dwarf", you);
        game.getAction().checkStateEffects(true);
        final List<Boolean> triggered = new ArrayList<>();
        game.subscribeToEvents(new Object() {
            @Subscribe
            public void result(final GameEventDieResult event) {
                triggered.add(game.getStack().hasSimultaneousStackEntries());
            }
        });
        RollDiceEffect.rollDiceForPlayer(null, you, 1, 6);

        assertEquals(triggered, List.of(false));
        assertTrue(game.getStack().hasSimultaneousStackEntries());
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
        PlanarDice.roll(you, null, null);

        assertEquals(recorder.thrown.size(), 1);
        assertEquals(recorder.results, Collections.emptyList());
    }
}
