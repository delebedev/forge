package forge.game.ability.effects;

import forge.ai.AITest;
import forge.ai.PlayerControllerAi;
import forge.game.Game;
import forge.game.ability.AbilityUtils;
import forge.game.ability.ApiType;
import forge.game.ability.effects.RollDiceEffect.DieRollResult;
import forge.game.card.Card;
import forge.game.card.CardFactory;
import forge.game.card.CounterEnumType;
import forge.game.cost.Cost;
import forge.game.cost.CostRemoveStoredRoll;
import forge.game.cost.PaymentDecision;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.staticability.StaticAbility;
import forge.game.zone.ZoneType;
import org.testng.annotations.Test;

import java.util.ArrayList;
import java.util.List;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

/** Dice results kept on a card, and dice a reroll hands to another player. */
public class StoredDiceTest extends AITest {

    /** A player who uses the first dice modifier offered, once, on the first die. */
    static final class Rerolls extends PlayerControllerAi {
        private Card used;

        Rerolls(final Game game, final Player player) {
            super(game, player, player.getLobbyPlayer());
        }

        @Override
        public StaticAbility chooseAbilityToModifyWith(final List<StaticAbility> abilities, final String message) {
            return used == null ? abilities.get(0) : null;
        }

        @Override
        public List<DieRollResult> chooseDiceToReroll(final List<DieRollResult> rolls, final int min, final int max) {
            return List.of(rolls.get(0));
        }

        @Override
        public boolean payCostDuringRoll(final Cost cost, final SpellAbility sa) {
            used = sa.getHostCard();
            used.setTapped(true);
            return true;
        }
    }

    private Game game;
    private Player you;
    private Player opponent;

    private void startGame() {
        game = initAndCreateGame();
        you = game.getPlayers().get(1);
        opponent = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, you);
    }

    private Rerolls rerolls(final Player player) {
        final Rerolls controller = new Rerolls(game, player);
        player.dangerouslySetController(controller);
        return controller;
    }

    /** Pippa's first ability rolls a die and makes it a token that keeps the result. */
    private Card dieToken(final Player player) {
        final Card pippa = addCard("Pippa, Duchess of Dice", player);
        for (final SpellAbility sa : pippa.getSpellAbilities()) {
            if (sa.getApi() == ApiType.RollDice) {
                sa.setActivatingPlayer(player);
                AbilityUtils.resolve(sa);
            }
        }
        for (final Card c : player.getCardsIn(ZoneType.Battlefield)) {
            if (c.isToken() && c.getType().hasSubtype("Die")) {
                return c;
            }
        }
        throw new AssertionError("Pippa made no Die among " + player.getCardsIn(ZoneType.Battlefield));
    }

    /** Centaur of Attention with its five stored results, then a copy of something else, as after Cytoshape. */
    private Card centaurCopying(final Card original, final Integer... results) {
        final Card centaur = addCard("Centaur of Attention", you);
        centaur.addStoredRolls(List.of(results));
        centaur.addCloneState(CardFactory.getCloneStates(original, centaur, original.getFirstSpellAbility()), game.getNextTimestamp());
        return centaur;
    }

    private SpellAbility storedRollAbility(final Card card, final Player activator) {
        for (final SpellAbility sa : card.getSpellAbilities()) {
            if (sa.getPayCosts().hasSpecificCostType(CostRemoveStoredRoll.class)) {
                sa.setActivatingPlayer(activator);
                return sa;
            }
        }
        throw new AssertionError("no ability of " + card + " uses a stored result");
    }

    private boolean pay(final SpellAbility sa, final int result) {
        final CostRemoveStoredRoll cost = sa.getPayCosts().getCostPartByType(CostRemoveStoredRoll.class);
        final Player payer = sa.getActivatingPlayer();
        assertTrue(cost.canPay(sa, payer, false));
        return cost.payAsDecided(payer, PaymentDecision.number(result), sa, false);
    }

    @Test
    public void rerollingAnOpponentsDieTokenUsesYourOwnWall() {
        startGame();
        final Card die = dieToken(opponent);
        final Card wall = addCard("Wall of Fortune", you);
        final Rerolls yours = rerolls(you);
        final Rerolls theirs = rerolls(opponent);

        final DieResultEventTest.Recorder recorder = new DieResultEventTest.Recorder();
        game.subscribeToEvents(recorder);
        final SpellAbility reroll = storedRollAbility(die, you);
        assertTrue(pay(reroll, die.getStoredRolls().get(0)));
        AbilityUtils.resolve(reroll);

        assertEquals(recorder.results.size(), 1);
        assertEquals(recorder.results.get(0).sa(), reroll.getView());
        assertEquals(List.of(recorder.results.get(0).result()), die.getStoredRolls());

        assertEquals(yours.used, wall);
        assertEquals(theirs.used, null);
        assertEquals(die.getStoredRolls().size(), 1);
    }

    @Test
    public void uninstallingOneResultKeepsTheOthers() {
        startGame();
        final Card centaur = centaurCopying(addCard("Socketed Sprocketer", you), 1, 2, 3, 6, 6);

        assertTrue(pay(storedRollAbility(centaur, you), 6));

        assertEquals(centaur.getStoredRolls(), List.of(1, 2, 3, 6));
    }

    @Test
    public void uninstallingAllWorksBeforeAnythingIsInstalled() {
        startGame();
        final Card sprocketer = addCard("Socketed Sprocketer", you);
        final SpellAbility sa = storedRollAbility(sprocketer, you);
        final CostRemoveStoredRoll all = new Cost("RemoveStoredRoll<Remove/6/Result/All>", true)
                .getCostPartByType(CostRemoveStoredRoll.class);

        assertTrue(all.canPay(sa, you, false));
        assertTrue(all.payAsDecided(you, PaymentDecision.number(1), sa, false));
    }

    @Test
    public void rerollingOneResultKeepsTheOthers() {
        startGame();
        final Card centaur = centaurCopying(dieToken(you), 1, 2, 3, 5, 6);
        addCard("Wall of Fortune", you);
        rerolls(you);

        final SpellAbility reroll = storedRollAbility(centaur, you);
        assertTrue(pay(reroll, 3));
        assertEquals(centaur.getStoredRolls(), List.of(1, 2, 5, 6));
        AbilityUtils.resolve(reroll);

        final List<Integer> results = new ArrayList<>(centaur.getStoredRolls());
        assertEquals(results.size(), 5);
        for (final Integer kept : List.of(1, 2, 5, 6)) {
            assertTrue(results.remove(kept));
        }
    }

    @Test
    public void aDieCopyWithNoResultsLeftHasZeroPower() {
        startGame();
        final Card sprocketer = addCard("Socketed Sprocketer", you);
        sprocketer.addStoredRolls(List.of(6));
        assertTrue(pay(storedRollAbility(sprocketer, you), 6));

        final Card die = dieToken(you);
        sprocketer.addCloneState(CardFactory.getCloneStates(die, sprocketer, die.getFirstSpellAbility()), game.getNextTimestamp());
        game.getAction().checkStaticAbilities();

        assertEquals(sprocketer.getNetPower(), 0);
    }

    @Test
    public void anOpponentsDieYouRerollIsYourThird() {
        startGame();
        final Card pippa = addCard("Pippa, Duchess of Dice", you);
        pippa.setSickness(false);
        addCards("Island", 3, you);
        final Card veggiesaur = addCard("Resolute Veggiesaur", you);
        game.getAction().checkStateEffects(true);
        RollDiceEffect.rollDiceForPlayer(null, you, 1, 6);
        RollDiceEffect.rollDiceForPlayer(null, you, 1, 6);
        assertFalse(game.getStack().hasSimultaneousStackEntries());

        final Rerolls yours = rerolls(you);
        RollDiceEffect.rollDiceForPlayer(null, opponent, 2, 6);
        playUntilStackClear(game);

        assertEquals(yours.used, pippa);
        assertEquals(you.getNumRollsThisTurn(), 3);
        assertEquals(veggiesaur.getCounters(CounterEnumType.P1P1), 1);
    }
}
