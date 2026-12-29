package forge.ai.blocking;

import com.google.common.collect.Iterables;
import com.google.common.collect.Lists;

import forge.ai.AiBlockController;
import forge.ai.ComputerUtilCard;
import forge.ai.LobbyPlayerAi;
import forge.ai.PlayerControllerAi;
import forge.ai.simulation.SimulationTest;
import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.game.Game;
import forge.game.GameRules;
import forge.game.GameStage;
import forge.game.GameType;
import forge.game.Match;
import forge.game.card.Card;
import forge.game.combat.Combat;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.player.RegisteredPlayer;
import forge.game.zone.ZoneType;
import org.testng.AssertJUnit;
import org.testng.annotations.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

public class BasicBlockTests extends SimulationTest {

    @Test
    public void noBlockingVsDeathtouch() {
        Game game = initAndCreateGame();
        Player attacker = game.getPlayers().get(1);
        Player defender = game.getPlayers().get(0);

        defender.setLife(10, null);

        String bears = "Grizzly Bears";
        String deathtouch = "Ankle Biter";

        Card bear1 = addCard(bears, defender);
        Card dtAttacker = addCard(deathtouch, attacker);

        int bearEvaluation = ComputerUtilCard.evaluateCreature(bear1);
        int dtEvaluation = ComputerUtilCard.evaluateCreature(dtAttacker);

        // Make sure the bears can attack
        bear1.setSickness(false);

        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, attacker);
        game.getAction().checkStateEffects(true);

        // Get the simulated game state after AI has declared attackers
        Combat combat = ((PlayerControllerAi)attacker.getController()).getAi().getPredictedCombat();
        combat.addAttacker(dtAttacker, defender);
        ((PlayerControllerAi)attacker.getController()).getAi().declareBlockersFor(defender, combat);

        // Check how many creatures are attacking
        int blockers = combat.getBlockers(dtAttacker).size();
        AssertJUnit.assertEquals("AI should not block", 0, blockers);
    }

    // Engulfing Slagwurm destroys every creature that blocks it, before combat damage: a blocker
    // spent on it deals no damage, and against trample it soaks none either.
    private int blockersAgainst(String attackerName, String grantedKeyword, int defenderLife,
            String blockerName, int blockerCount) {
        Game game = initAndCreateGame();
        Player attacker = game.getPlayers().get(1);
        Player defender = game.getPlayers().get(0);

        defender.setLife(defenderLife, null);

        Card threat = addCard(attackerName, attacker);
        threat.setSickness(false);
        if (grantedKeyword != null) {
            threat.addChangedCardKeywords(Lists.newArrayList(grantedKeyword), null, false,
                    game.getNextTimestamp(), null);
        }
        for (int i = 0; i < blockerCount; i++) {
            addCard(blockerName, defender);
        }

        game.getPhaseHandler().devModeSet(PhaseType.COMBAT_DECLARE_ATTACKERS, attacker);
        game.getAction().checkStateEffects(true);

        // the combat has to be the game's own, or the AI's combat trigger checks find no combat
        Combat combat = new Combat(attacker);
        combat.addAttacker(threat, defender);
        game.getPhaseHandler().setCombat(combat);

        ((PlayerControllerAi) attacker.getController()).getAi().declareBlockersFor(defender, combat);
        return combat.getBlockers(threat).size();
    }

    @Test
    public void noGangBlockAgainstBlockerDestroyer() {
        // two Craw Wurms deal 12 and only one of them looks killable, so the AI used to gang up
        // and kill nothing: both are destroyed on block, before they deal any damage
        AssertJUnit.assertEquals("AI should not gang block a creature that destroys its blockers",
                0, blockersAgainst("Engulfing Slagwurm", null, 20, "Craw Wurm", 3));
        // but it should still chump when the damage would otherwise be lethal
        AssertJUnit.assertEquals("AI should still chump block to survive",
                1, blockersAgainst("Engulfing Slagwurm", null, 9, "Craw Wurm", 3));
    }

    @Test
    public void noChumpBlockAgainstTramplingBlockerDestroyer() {
        // the chump dies before damage, so all of it tramples through anyway (the same board
        // without trample is the chump asserted above)
        AssertJUnit.assertEquals("AI should not chump block a trampler that destroys its blockers",
                0, blockersAgainst("Engulfing Slagwurm", "Trample", 9, "Craw Wurm", 3));
    }

    @Test
    public void noNonLethalGangBlockAgainstBlockerDestroyer() {
        // 0/8 walls survive 7 damage, so this double block looks free - but they are destroyed
        // before the damage step, and the attacker takes none
        AssertJUnit.assertEquals("AI should not make a 'nobody dies' block that kills both blockers",
                0, blockersAgainst("Engulfing Slagwurm", "Menace", 20, "Wall of Stone", 2));
        // the same block against a creature with no such trigger is still worth making
        AssertJUnit.assertEquals("AI should still block a menace attacker its walls survive",
                2, blockersAgainst("Craw Wurm", "Menace", 20, "Wall of Stone", 2));
    }


    @Test
    public void blocksLethalCommanderWhenAnotherOpponentIsTheFirstDefender() {
        Deck deck = new Deck();
        deck.getOrCreate(DeckSection.Commander).add("Kalamax, the Stormsire", 1);
        List<RegisteredPlayer> players = Lists.newArrayList(
                RegisteredPlayer.forCommander(deck).setPlayer(new LobbyPlayerAi("attacker", null)),
                RegisteredPlayer.forCommander(deck).setPlayer(new LobbyPlayerAi("p2", null)),
                RegisteredPlayer.forCommander(deck).setPlayer(new LobbyPlayerAi("p3", null)));
        GameRules rules = new GameRules(GameType.Commander);
        Game game = new Game(players, rules, new Match(rules, players, "Test"));
        for (Player p : game.getPlayers()) {
            p.initVariantsZones(p.getRegisteredPlayer());
        }
        game.setAge(GameStage.Play);
        Player attacker = game.getPlayers().get(0);

        Card commander = attacker.getCardsIn(ZoneType.Command).stream()
                .filter(Card::isCommander).findFirst().get();
        commander = game.getAction().moveToPlay(commander, null, null);
        commander.setSickness(false);
        game.getPhaseHandler().devModeSet(PhaseType.COMBAT_DECLARE_ATTACKERS, attacker);

        Combat combat = new Combat(attacker);
        Player defender = (Player) Iterables.getLast(combat.getDefenders());
        AssertJUnit.assertNotSame(defender, combat.getDefenders().get(0));
        Card bears = addCard("Grizzly Bears", defender);
        // four damage from the commander now makes 21
        defender.addCommanderDamage(commander, 17);
        game.getAction().checkStateEffects(true);
        combat.addAttacker(commander, defender);
        game.getPhaseHandler().setCombat(combat);

        ((PlayerControllerAi) defender.getController()).getAi().declareBlockersFor(defender, combat);

        AssertJUnit.assertEquals("AI should chump block lethal commander damage",
                Lists.newArrayList(bears), Lists.newArrayList(combat.getBlockers(commander)));
    }

    // one step per attacker must not cost one stack frame per attacker
    @Test
    public void chumpBlocksThousandsOfAttackersOnASmallStack() throws InterruptedException {
        Game game = initAndCreateGame();
        Player attacker = game.getPlayers().get(1);
        Player defender = game.getPlayers().get(0);
        defender.setLife(5, null);
        addCard("Grizzly Bears", defender);

        Combat combat = new Combat(attacker);
        for (int i = 0; i < 2000; i++) {
            // flying: the Bears cannot block any of them
            combat.addAttacker(addCard("Wind Drake", attacker), defender);
        }
        game.getPhaseHandler().devModeSet(PhaseType.COMBAT_DECLARE_ATTACKERS, attacker);

        AtomicReference<Throwable> thrown = new AtomicReference<>();
        Thread thread = new Thread(null, () -> {
            try {
                // the cache keeps the test fast: sorting the attackers looks up board statics on every comparison
                game.getReplacementHandler().withStableCantHappenChecks(() -> {
                    new AiBlockController(defender, false).assignBlockersForCombat(combat);
                    return null;
                });
            } catch (Throwable t) {
                thrown.set(t);
            }
        }, "small-stack", 160 * 1024);
        thread.start();
        thread.join();

        AssertJUnit.assertNull(String.valueOf(thrown.get()), thrown.get());
        AssertJUnit.assertEquals(0, combat.getAllBlockers().size());
    }

    @Test
    public void chumpBlocksAnAttackerAfterSkippedOnes() {
        Game game = initAndCreateGame();
        Player attacker = game.getPlayers().get(1);
        Player defender = game.getPlayers().get(0);
        defender.setLife(8, null);

        // by power: the flyer and the menace creature come first, and the only blocker is for neither
        Card flyer = addCard("Air Elemental", attacker);
        Card menace = addCard("Boggart Brute", attacker);
        Card bears = addCard("Grizzly Bears", attacker);
        Card memnite = addCard("Memnite", defender);
        game.getPhaseHandler().devModeSet(PhaseType.COMBAT_DECLARE_ATTACKERS, attacker);
        game.getAction().checkStateEffects(true);

        Combat combat = new Combat(attacker);
        for (Card c : new Card[] {flyer, menace, bears}) {
            combat.addAttacker(c, defender);
        }
        new AiBlockController(defender, false).assignBlockersForCombat(combat);

        AssertJUnit.assertEquals(Lists.newArrayList(memnite), Lists.newArrayList(combat.getBlockers(bears)));
        AssertJUnit.assertEquals(1, combat.getAllBlockers().size());
    }

    // menace, trample and flying attackers against small blockers, life in danger
    @Test
    public void chumpBlocksOfSeveralAttackers() {
        Game game = initAndCreateGame();
        Player attacker = game.getPlayers().get(1);
        Player defender = game.getPlayers().get(0);
        defender.setLife(8, null);

        List<Card> attackers = new ArrayList<>();
        for (String name : new String[] {"Colossal Dreadmaw", "Boggart Brute", "Air Elemental", "Craw Wurm",
                "Hill Giant", "Rumbling Baloth"}) {
            attackers.add(addCard(name, attacker));
        }
        addCard("Memnite", defender);
        addCard("Raging Goblin", defender);
        addCard("Eager Cadet", defender);
        game.getPhaseHandler().devModeSet(PhaseType.COMBAT_DECLARE_ATTACKERS, attacker);
        game.getAction().checkStateEffects(true);

        Combat combat = new Combat(attacker);
        for (Card c : attackers) {
            combat.addAttacker(c, defender);
        }
        new AiBlockController(defender, false).assignBlockersForCombat(combat);

        List<String> blocks = new ArrayList<>();
        for (Card c : attackers) {
            for (Card blocker : combat.getBlockers(c)) {
                blocks.add(blocker.getName() + " blocks " + c.getName());
            }
        }
        AssertJUnit.assertEquals(Lists.newArrayList("Memnite blocks Craw Wurm", "Eager Cadet blocks Hill Giant",
                "Raging Goblin blocks Rumbling Baloth"), blocks);
    }
}
