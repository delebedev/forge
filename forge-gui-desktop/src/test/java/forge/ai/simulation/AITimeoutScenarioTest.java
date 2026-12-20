package forge.ai.simulation;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.TimeUnit;
import java.util.Map;

import forge.game.zone.ZoneType;
import org.testng.Assert;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.Test;

import forge.ai.AiAttackController;
import forge.ai.AiController;
import forge.ai.ComputerUtilCombat;
import forge.ai.PlayerControllerAi;
import forge.game.Game;
import forge.game.GameEntity;
import forge.game.card.Card;
import forge.game.combat.Combat;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.util.AITimeoutTracker;
import forge.util.MyRandom;

/**
 * Scenario tests for the cooperative AI deadline (PR #12265).
 *
 * HOW THE DEADLINE IS FORCED: instead of racing a real 1-2 second timer (flaky on CI), each test opens an
 * "already expired" session for the AI player with {@link #expireSession(Player)}. AiController nests its own
 * begin()/arm() inside that session, so it inherits the expired deadline and the first AITimeoutTracker.check()
 * throws Expired - exactly what happens when the real timer runs out, only deterministic. Each scenario also has a
 * CONTROL run with a normal deadline so a wrong test setup shows up as a failing control, not as a false alarm.
 *
 */
public class AITimeoutScenarioTest extends SimulationTest {
    private static final long EXPIRED_NANOS = 1_000_000L; // 1 ms: gone before the AI starts
    private int sessionPlayerId = -1;

    @AfterMethod
    public void closeSession() {
        if (sessionPlayerId >= 0) {
            AITimeoutTracker.end(sessionPlayerId);
            sessionPlayerId = -1;
        }
    }

    // ---------------------------------------------------------------------------------------------
    // 1. must-attack creature + timeout
    // ---------------------------------------------------------------------------------------------

    @Test
    public void mustAttackCreatureAttacksNormally_control() {
        final Game game = initAndCreateGame();
        final Player ai = aiPlayer(game, 0);
        final Card juggernaut = addCard("Juggernaut", ai);
        startCombatStep(game, ai, PhaseType.COMBAT_DECLARE_ATTACKERS);

        final Combat combat = newCombat(game, ai);
        aiOf(ai).declareAttackers(ai, combat);

        Assert.assertTrue(combat.getAttackers().contains(juggernaut), "control: Juggernaut must attack");
    }

    @Test
    public void mustAttackCreatureStillAttacksWhenDeadlineAlreadyPassed() {
        final Game game = initAndCreateGame();
        final Player ai = aiPlayer(game, 0);
        final Card juggernaut = addCard("Juggernaut", ai);
        startCombatStep(game, ai, PhaseType.COMBAT_DECLARE_ATTACKERS);

        final Combat combat = newCombat(game, ai);
        expireSession(ai);
        final long t0 = System.nanoTime();
        aiOf(ai).declareAttackers(ai, combat);
        final long elapsedMs = (System.nanoTime() - t0) / 1_000_000L;

        Assert.assertTrue(combat.getAttackers().contains(juggernaut),
                "timeout must fall back to the legal/mandatory attack declaration");
        Assert.assertTrue(elapsedMs < 1000, "AI must stop at the deadline, took " + elapsedMs + " ms");
    }

    @Test
    public void lateWorkersNeverTouchCombatAfterDeadline() throws Exception {
        // many must-attackers -> the parallel must-attack check has real work; after the deadline the combat must stay
        // stable (no ConcurrentModification / attackers appearing afterwards)
        final Game game = initAndCreateGame();
        final Player ai = aiPlayer(game, 0);
        for (int i = 0; i < 8; i++) {
            addCard("Juggernaut", ai);
        }
        startCombatStep(game, ai, PhaseType.COMBAT_DECLARE_ATTACKERS);

        final Combat combat = newCombat(game, ai);
        expireSession(ai);
        aiOf(ai).declareAttackers(ai, combat);
        final int atReturn = combat.getAttackers().size();
        Thread.sleep(300); // give zombie workers time to misbehave
        Assert.assertEquals(combat.getAttackers().size(), atReturn, "combat changed after declareAttackers returned");
        Assert.assertEquals(atReturn, 8, "all mandatory attackers must be declared");
    }

    // ---------------------------------------------------------------------------------------------
    // 2. lure / must-block when the deadline fires mid-block
    // ---------------------------------------------------------------------------------------------

    @Test
    public void lureForcesBlocksNormally_control() {
        final Game game = initAndCreateGame();
        final Player attacker = game.getPlayers().get(1);
        final Player ai = aiPlayer(game, 0);
        final Card elf = addCard("Taunting Elf", attacker); // "All creatures able to block it do so"
        final Card bear1 = addCard("Grizzly Bears", ai);
        final Card bear2 = addCard("Grizzly Bears", ai);
        final Combat combat = attack(game, attacker, ai, elf);

        aiOf(ai).declareBlockersFor(ai, combat);

        Assert.assertTrue(combat.getBlockers(elf).contains(bear1) && combat.getBlockers(elf).contains(bear2),
                "control: both bears must block the lure creature");
    }

    @Test
    public void lureStillForcesBlocksWhenDeadlineAlreadyPassed() {
        final Game game = initAndCreateGame();
        final Player attacker = game.getPlayers().get(1);
        final Player ai = aiPlayer(game, 0);
        final Card elf = addCard("Taunting Elf", attacker);
        final Card bear1 = addCard("Grizzly Bears", ai);
        final Card bear2 = addCard("Grizzly Bears", ai);
        final Combat combat = attack(game, attacker, ai, elf);

        expireSession(ai);
        aiOf(ai).declareBlockersFor(ai, combat);

        Assert.assertTrue(combat.getBlockers(elf).contains(bear1) && combat.getBlockers(elf).contains(bear2),
                "completeRequiredBlocks must still honour the lure after a timeout");
    }

    // ---------------------------------------------------------------------------------------------
    // 2b. a replay cuts where the recorded game did, whatever its own clock says
    // ---------------------------------------------------------------------------------------------

    @Test
    public void replayedBlocksFollowTheRecordedCutsNotTheClock() {
        final List<Long> cuts = new ArrayList<>();
        final List<Long> none = new ArrayList<>();

        // recorded on a slow machine: the AI's clock runs past the limit, so it does not block
        AITimeoutTracker.journalCuts(cuts::add);
        final Decision slow = goodBlock(true);
        Assert.assertTrue(slow.blocks.isEmpty(), "setup: the cut decision blocks nothing");
        Assert.assertFalse(cuts.isEmpty(), "setup: the clock cut the recorded decision");

        // recorded on a fast machine: no cut, the AI blocks
        AITimeoutTracker.journalCuts(none::add);
        final Decision fast = goodBlock(false);
        Assert.assertTrue(fast.blocks.contains("Centaur Courser"), "setup: the uncut decision blocks");
        Assert.assertTrue(fast.draws > slow.draws, "setup: only the uncut decision draws for the random trade, so a"
                + " replay that leaves the stream elsewhere fails below");
        Assert.assertTrue(none.isEmpty(), "setup: nothing cut the fast decision");

        // each replayed on the other machine decides as recorded and leaves the random stream where it did
        AITimeoutTracker.replayCuts(c -> Assert.fail("a replay records no cuts"), cuts.stream().mapToLong(Long::longValue).toArray());
        Assert.assertEquals(goodBlock(false), slow, "a fast replay of the slow game");
        AITimeoutTracker.replayCuts(c -> Assert.fail("a replay records no cuts"), new long[0]);
        Assert.assertEquals(goodBlock(true), fast, "a slow replay of the fast game");
    }

    private record Decision(List<String> blocks, long draws) { }

    @Test
    public void replayedSpellsFollowTheRecordedEvalWaitNotTheClock() throws InterruptedException {
        final List<Long> none = new ArrayList<>();
        AITimeoutTracker.journalCuts(none::add);
        final Decision fast = castBears(false);
        Assert.assertEquals(fast.blocks, List.of("Grizzly Bears"), "setup: the uncut decision casts the bears");
        Assert.assertTrue(none.isEmpty(), "setup: nothing cut the fast decision");
        AITimeoutTracker.replayCuts(c -> Assert.fail("a replay records no cuts"), new long[0]);
        Assert.assertEquals(castBears(true), fast, "a slow replay of the fast game waits for the eval thread");
        Assert.assertFalse(AITimeoutTracker.replayReadUnjournaledClock(), "the slow replay repeated the fast game");

        // recorded on a slow machine, the eval wait gives up before the eval thread starts (only the wait can record
        // that cut) or after (the thread's own check records one too); which, is a thread race, so several recordings
        // usually meet both. AITimeoutTrackerTest covers each shape on its own.
        for (int i = 0; i < 10; i++) {
            final List<Long> cuts = new ArrayList<>();
            AITimeoutTracker.journalCuts(cuts::add);
            final Decision slow = castBears(true);
            Assert.assertTrue(slow.blocks.isEmpty(), "setup: the cut decision casts nothing");
            AITimeoutTracker.replayCuts(c -> Assert.fail("a replay records no cuts"),
                    cuts.stream().mapToLong(Long::longValue).toArray());
            Assert.assertEquals(castBears(false), slow, "a fast replay of the slow game, cut at " + cuts);
            Assert.assertFalse(AITimeoutTracker.replayReadUnjournaledClock(), "the replay repeated the game cut at " + cuts);
        }
    }

    /** The AI's second main phase with Grizzly Bears in hand and two Forests: what it casts and how far the stream moved. */
    private Decision castBears(final boolean expired) throws InterruptedException {
        final Game game = initAndCreateGame();
        final Player ai = aiPlayer(game, 0);
        addCard("Forest", ai);
        addCard("Forest", ai);
        addCardToZone("Grizzly Bears", ai, ZoneType.Hand);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN2, ai);
        game.getAction().checkStateEffects(true);
        MyRandom.setRandom(new Random(7));
        final long before = MyRandom.callCount();
        final long key = AITimeoutTracker.key(game.getId(), ai.getId());
        AITimeoutTracker.scaleClock(expired ? 1_000_000 : 1);
        AITimeoutTracker.begin(key, TimeUnit.SECONDS.toNanos(15));
        final List<SpellAbility> chosen;
        try {
            if (expired) {
                // well past the limit on this clock before the AI starts: the eval wait gives up at once, almost
                // always before the eval thread runs, which is the cut only the wait itself can record
                Thread.sleep(2);
            }
            chosen = ((PlayerControllerAi) ai.getController()).chooseSpellAbilityToPlay();
        } finally {
            AITimeoutTracker.end(key);
            AITimeoutTracker.scaleClock(1);
        }
        final List<String> cast = new ArrayList<>();
        if (chosen != null) {
            for (final SpellAbility sa : chosen) {
                cast.add(sa.getHostCard().getName());
            }
        }
        return new Decision(cast, MyRandom.callCount() - before);
    }

    /**
     * A 3/3 that can kill an attacking 2/2 and survive, and a 2/2 that can only trade with a second one, which the AI
     * decides at random; whether the AI blocks and how far the random stream moved.
     */
    private Decision goodBlock(final boolean expired) {
        final Game game = initAndCreateGame();
        final Player attacker = game.getPlayers().get(1);
        final Player ai = aiPlayer(game, 0);
        final Card bear = addCard("Grizzly Bears", attacker);
        final Card otherBear = addCard("Grizzly Bears", attacker);
        addCard("Centaur Courser", ai);
        addCard("Grizzly Bears", ai);
        final Combat combat = attack(game, attacker, ai, bear, otherBear);
        MyRandom.setRandom(new Random(7));
        final long before = MyRandom.callCount();
        // the session AiController nests in, with the browser's 15 s limit. A slow device is the AI's one clock run
        // a million times as fast: the limit is gone within microseconds, and every read the AI makes sees it.
        final long key = AITimeoutTracker.key(game.getId(), ai.getId());
        AITimeoutTracker.scaleClock(expired ? 1_000_000 : 1);
        AITimeoutTracker.begin(key, TimeUnit.SECONDS.toNanos(15));
        try {
            aiOf(ai).declareBlockersFor(ai, combat);
        } finally {
            AITimeoutTracker.end(key);
            AITimeoutTracker.scaleClock(1);
        }
        final List<String> blocks = new ArrayList<>();
        for (final Card c : combat.getAllBlockers()) {
            blocks.add(c.getName());
        }
        return new Decision(blocks, MyRandom.callCount() - before);
    }

    @AfterMethod
    public void stopCutJournal() {
        AITimeoutTracker.stopJournal();
        AITimeoutTracker.scaleClock(1);
    }

    // ---------------------------------------------------------------------------------------------
    // 3. lethal attack + timeout: the AI must at least chump instead of ending with no blocks
    // ---------------------------------------------------------------------------------------------

    @Test
    public void lethalAttackIsChumpedWhenDeadlineAlreadyPassed() {
        final Game game = initAndCreateGame();
        final Player attacker = game.getPlayers().get(1);
        final Player ai = aiPlayer(game, 0);
        ai.setLife(3, null);
        final Card a1 = addCard("Grizzly Bears", attacker);
        final Card a2 = addCard("Grizzly Bears", attacker);
        addCard("Grizzly Bears", ai); // one potential chump blocker
        final Combat combat = attack(game, attacker, ai, a1, a2);
        Assert.assertTrue(ComputerUtilCombat.lifeThatWouldRemain(ai, combat) <= 0, "setup: unblocked attack is lethal");

        expireSession(ai);
        aiOf(ai).declareBlockersFor(ai, combat);

        Assert.assertFalse(combat.getAllBlockers().isEmpty(), "AI must not be left without blocks while facing lethal");
        Assert.assertTrue(ComputerUtilCombat.lifeThatWouldRemain(ai, combat) > 0, "AI must survive the combat");
    }

    // ---------------------------------------------------------------------------------------------
    // 4. Propaganda-style attack cost + timeout
    // ---------------------------------------------------------------------------------------------

    @Test
    public void unpayableAttackCostIsRespected_control() {
        final Game game = initAndCreateGame();
        final Player ai = aiPlayer(game, 0);
        final Player defender = game.getPlayers().get(1);
        addCard("Propaganda", defender); // creatures can't attack its controller unless their controller pays {2}
        final Card juggernaut = addCard("Juggernaut", ai); // wants to attack, AI has no mana
        startCombatStep(game, ai, PhaseType.COMBAT_DECLARE_ATTACKERS);

        final Combat combat = newCombat(game, ai);
        aiOf(ai).declareAttackers(ai, combat);

        Assert.assertFalse(combat.getAttackers().contains(juggernaut), "control: can't pay Propaganda -> no attack");
    }

    @Test
    public void unpayableAttackCostIsRespectedWhenDeadlineAlreadyPassed() {
        final Game game = initAndCreateGame();
        final Player ai = aiPlayer(game, 0);
        final Player defender = game.getPlayers().get(1);
        addCard("Propaganda", defender);
        final Card juggernaut = addCard("Juggernaut", ai);
        startCombatStep(game, ai, PhaseType.COMBAT_DECLARE_ATTACKERS);

        final Combat combat = newCombat(game, ai);
        expireSession(ai);
        aiOf(ai).declareAttackers(ai, combat);

        Assert.assertFalse(combat.getAttackers().contains(juggernaut),
                "removeUnpayableAttackers must also run after a timeout");
    }

    // ---------------------------------------------------------------------------------------------
    // 5. predicting a HUMAN's attack must not light up that player's timer bar
    // ---------------------------------------------------------------------------------------------

    @Test
    public void predictingHumanAttackDoesNotTrackTimer() throws Exception {
        final Game game = initAndCreateGame();
        final Player ai = aiPlayer(game, 0);
        final Player human = humanPlayer(game, 1);
        addCard("Grizzly Bears", human);
        addCard("Grizzly Bears", ai);
        startCombatStep(game, human, PhaseType.COMBAT_DECLARE_ATTACKERS);

        final Map<?, ?> slots = trackerSlots();
        final long humanKey = AITimeoutTracker.key(game.getId(), human.getId());
        final long aiKey = AITimeoutTracker.key(game.getId(), ai.getId());
        slots.remove(humanKey);
        slots.remove(aiKey);

        // what AI code does when it predicts the opponent's attack (e.g. while evaluating a spell)
        new AiAttackController(human).declareAttackers(new Combat(human));
        Assert.assertFalse(slots.containsKey(humanKey), "a human's predicted attack must not open a timer session");

        // control: a real AI attack does open (and close) a session
        new AiAttackController(ai).declareAttackers(newCombat(game, ai));
        Assert.assertTrue(slots.containsKey(aiKey), "control: AI attack tracks its timer");
        Assert.assertFalse(AITimeoutTracker.isActive(aiKey), "session must be closed again");
    }

    // ---------------------------------------------------------------------------------------------
    // helpers (ADAPT HERE if the harness differs)
    // ---------------------------------------------------------------------------------------------

    /** Opens a session for the player whose deadline has already passed; nested AI sessions inherit it. */
    private void expireSession(final Player p) {
        sessionPlayerId = p.getId();
        AITimeoutTracker.begin(sessionPlayerId, EXPIRED_NANOS);
        try {
            Thread.sleep(20);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static Player aiPlayer(final Game game, final int idx) {
        final Player p = game.getPlayers().get(idx);
        p.dangerouslySetController(new PlayerControllerAi(game, p, p.getLobbyPlayer()));
        return p;
    }

    /** AI-brained controller that reports itself as human, like a human-controlled seat in a real match. */
    private static Player humanPlayer(final Game game, final int idx) {
        final Player p = game.getPlayers().get(idx);
        p.dangerouslySetController(new PlayerControllerAi(game, p, p.getLobbyPlayer()) {
            @Override
            public boolean isAI() {
                return false;
            }
        });
        return p;
    }

    private static AiController aiOf(final Player p) {
        return ((PlayerControllerAi) p.getController()).getAi();
    }

    private static void startCombatStep(final Game game, final Player active, final PhaseType phase) {
        game.getPhaseHandler().devModeSet(phase, active);
        for (final Card c : active.getCardsIn(ZoneType.Battlefield)) {
            c.setSickness(false); // addCard leaves creatures summoning-sick
        }
        game.getAction().checkStateEffects(true); // apply static abilities (Propaganda, must-attack, lure ...)
        for (final Card c : active.getCardsIn(ZoneType.Battlefield)) {
            Assert.assertFalse(c.isSick(), "setup: " + c + " is still summoning-sick");
        }
    }

    private static Combat newCombat(final Game game, final Player attacker) {
        final Combat combat = new Combat(attacker);
        game.getPhaseHandler().setCombat(combat);
        return combat;
    }

    /** Builds a combat where `attacker` attacks `defender` with the given creatures, in the declare blockers step. */
    private static Combat attack(final Game game, final Player attacker, final Player defender, final Card... attackers) {
        startCombatStep(game, attacker, PhaseType.COMBAT_DECLARE_BLOCKERS);
        final Combat combat = new Combat(attacker);
        for (final Card c : attackers) {
            combat.addAttacker(c, (GameEntity) defender);
        }
        game.getPhaseHandler().setCombat(combat);
        return combat;
    }

    /** The tracker has no "was begin() called" accessor; a slot only exists once begin() ran for that player id. */
    private static Map<?, ?> trackerSlots() throws Exception {
        final Field f = AITimeoutTracker.class.getDeclaredField("SLOTS");
        f.setAccessible(true);
        return (Map<?, ?>) f.get(null);
    }
}