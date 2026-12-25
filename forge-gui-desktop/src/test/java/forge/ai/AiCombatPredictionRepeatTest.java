package forge.ai;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.testng.AssertJUnit;
import org.testng.annotations.Test;

import forge.game.Game;
import forge.game.card.Card;
import forge.game.combat.Combat;
import forge.game.combat.CombatUtil;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.trigger.TriggerBlocks;
import forge.game.trigger.TriggerType;

/**
 * An attack decision predicts one enemy combat for each creature that might stay home, and each prediction asks of the
 * same pairs of creatures which would destroy the other. Counts how often that is worked out, and checks when it must
 * be worked out again.
 */
public class AiCombatPredictionRepeatTest extends AITest {

    /** Counts how often a trigger in play is weighed; every worked-out answer about a pair of creatures does that. */
    private static AtomicInteger countPairQuestions(final Card host) {
        final AtomicInteger asked = new AtomicInteger();
        host.addTrigger(new TriggerBlocks(Map.of("Mode", "Blocks", "ValidCard", "Card.Self", "TriggerZones", "Battlefield",
                "TriggerDescription", "When CARDNAME blocks, nothing happens."), host, true) {
            @Override
            public Card getHostCard() {
                asked.incrementAndGet();
                return super.getHostCard();
            }

            @Override
            public TriggerType getMode() {
                return TriggerType.Blocks;
            }
        });
        return asked;
    }

    private static Combat attackWith(final Player attacker, final Player defender) {
        final Combat combat = new Combat(attacker);
        for (final Card c : attacker.getCreaturesInPlay()) {
            combat.addAttacker(c, defender);
        }
        return combat;
    }

    private static void predictBlocks(final Player attacker, final Player defender) {
        new AiBlockController(defender, false).assignBlockersForCombat(attackWith(attacker, defender));
    }

    @Test
    public void predictingTheSameCombatAgainAsksNothingNew() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(1);
        final Player opp = game.getPlayers().get(0);
        ai.setLife(5, null);
        addCards("Grizzly Bears", 6, opp);
        addCards("Centaur Courser", 6, ai);
        final AtomicInteger asked = countPairQuestions(addCard("Darksteel Relic", ai));
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);

        game.getReplacementHandler().withStableCantHappenChecks(() -> {
            predictBlocks(opp, ai);
            final int once = asked.get();
            AssertJUnit.assertTrue("the first prediction asks", once > 0);
            for (int i = 0; i < 5; i++) {
                predictBlocks(opp, ai);
            }
            AssertJUnit.assertEquals(once, asked.get());
            return null;
        });
    }

    @Test
    public void anAnswerFromInsideARecursionGuardIsNotUsedOutside() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(1);
        final Player opp = game.getPlayers().get(0);
        final Card skeletons = addCard("Drudge Skeletons", ai);
        addCard("Swamp", ai);
        final Card courser = addCard("Centaur Courser", opp);
        game.getPhaseHandler().devModeSet(PhaseType.COMBAT_DECLARE_BLOCKERS, opp);
        final Combat combat = attackWith(opp, ai);
        game.getPhaseHandler().setCombat(combat);
        game.getAction().checkStaticAbilities();
        final SpellAbility regenerate = skeletons.getSpellAbilities().stream().filter(SpellAbility::isActivatedAbility)
                .findFirst().orElseThrow();

        game.getReplacementHandler().withStableCantHappenChecks(() -> {
            AssertJUnit.assertTrue("can't count on the ability that is being weighed", ComputerUtil.protectRecursion(regenerate,
                    () -> ComputerUtilCombat.canDestroyBlocker(ai, skeletons, courser, combat, false), false));
            AssertJUnit.assertFalse("regenerates", ComputerUtilCombat.canDestroyBlocker(ai, skeletons, courser, combat, false));
            return null;
        });
    }

    @Test
    public void aBlockInTheGamesOwnCombatMakesItAskAgain() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(1);
        final Player opp = game.getPlayers().get(0);
        final Card first = addCard("Grizzly Bears", opp);
        final Card second = addCard("Grizzly Bears", opp);
        final Card blocker = addCard("Centaur Courser", ai);
        final Card other = addCard("Ornithopter", ai);
        game.getPhaseHandler().devModeSet(PhaseType.COMBAT_DECLARE_BLOCKERS, opp);
        final Combat combat = attackWith(opp, ai);
        game.getPhaseHandler().setCombat(combat);
        other.addStaticAbility("Mode$ CantBlockBy | ValidAttacker$ Creature.blocked | ValidBlocker$ Creature"
                + " | Description$ Blocked creatures can't be blocked by more creatures.");

        game.getReplacementHandler().withStableCantHappenChecks(() -> {
            AssertJUnit.assertTrue(CombatUtil.canBlock(first, blocker));
            combat.setBlocked(first, true);
            AssertJUnit.assertFalse("the attacker became blocked", CombatUtil.canBlock(first, blocker));

            AssertJUnit.assertTrue(CombatUtil.canBlock(second, blocker));
            other.addStaticAbility("Mode$ CantBlockBy | ValidAttacker$ Creature | ValidBlocker$ Creature"
                    + " | Description$ Creatures can't be blocked.");
            AssertJUnit.assertTrue("remembered while nothing happened", CombatUtil.canBlock(second, blocker));
            combat.addBlocker(first, other);
            AssertJUnit.assertFalse("a creature was assigned to block", CombatUtil.canBlock(second, blocker));
            return null;
        });
    }

    @Test
    public void takingABlockBackInTheGamesOwnCombatMakesItAskAgain() {
        final List<TakeBack> ways = List.of(
                (combat, attacker, blocker) -> combat.removeFromCombat(blocker),
                Combat::removeBlockAssignment,
                (combat, attacker, blocker) -> combat.undoBlockingAssignment(blocker));
        for (int i = 0; i < ways.size(); i++) {
            final TakeBack way = ways.get(i);
            final String name = "way " + i;
            final Game game = initAndCreateGame();
            final Player ai = game.getPlayers().get(1);
            final Player opp = game.getPlayers().get(0);
            final Card first = addCard("Grizzly Bears", opp);
            final Card second = addCard("Grizzly Bears", opp);
            final Card blocker = addCard("Centaur Courser", ai);
            final Card other = addCard("Ornithopter", ai);
            game.getPhaseHandler().devModeSet(PhaseType.COMBAT_DECLARE_BLOCKERS, opp);
            final Combat combat = attackWith(opp, ai);
            game.getPhaseHandler().setCombat(combat);
            combat.addBlocker(first, other);
            // the search for this mode is remembered too, so the card must be among its results from the start
            other.addStaticAbility("Mode$ CantBlockBy | ValidAttacker$ Creature.Black | ValidBlocker$ Creature"
                    + " | Description$ Black creatures can't be blocked.");

            game.getReplacementHandler().withStableCantHappenChecks(() -> {
                AssertJUnit.assertTrue(name, CombatUtil.canBlock(second, blocker));
                other.addStaticAbility("Mode$ CantBlockBy | ValidAttacker$ Creature | ValidBlocker$ Creature"
                        + " | Description$ Creatures can't be blocked.");
                AssertJUnit.assertTrue(name + ": remembered while nothing happened", CombatUtil.canBlock(second, blocker));
                way.takeBack(combat, first, other);
                AssertJUnit.assertFalse(name + ": the block was taken back", CombatUtil.canBlock(second, blocker));
                return null;
            });
        }
    }

    private interface TakeBack {
        void takeBack(Combat combat, Card attacker, Card blocker);
    }

    /** A name that is missing there would silently lose its rule. */
    @Test
    public void everyCardThatReplacesDamageIsLookedFor() throws IOException {
        final Path source = Path.of("../forge-game/src/main/java/forge/game");
        final String lookedFor = Files.readString(source.resolve("NamedDamageReplacers.java"));
        int names = 0;
        for (final String file : new String[] {"card/Card.java", "player/Player.java"}) {
            final String code = Files.readString(source.resolve(file));
            final int start = code.indexOf("int staticReplaceDamage(");
            final Matcher name = Pattern.compile("\\bc\\.getName\\(\\)\\.equals\\((\"[^\"]+\")\\)").matcher(code.substring(start, code.indexOf("\n    }", start)));
            while (name.find()) {
                names++;
                AssertJUnit.assertTrue(name.group(1), lookedFor.contains(name.group(1)));
            }
        }
        AssertJUnit.assertTrue("found the names", names > 20);
    }
}
