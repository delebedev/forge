package forge.ai;

import forge.card.mana.ManaCost;
import forge.card.mana.ManaCostShard;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.card.CardCollectionView;
import forge.game.combat.Combat;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import org.testng.AssertJUnit;
import org.testng.annotations.Test;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

public class AiTransformPaymentTest extends AITest {
    private final AtomicInteger waterbendQuestions = new AtomicInteger();

    /** Each side has Aang, Swift Savior (Waterbend {8}: Transform Aang), eight Islands and other creatures. */
    private Game boardWithWaterbenders(int others, PhaseType phase) {
        Game game = initAndCreateGame();
        for (Player p : game.getPlayers()) {
            p.dangerouslySetController(new PlayerControllerAi(game, p, p.getLobbyPlayer()) {
                @Override
                public Map<Card, ManaCostShard> chooseCardsForConvokeOrImprovise(SpellAbility sa, ManaCost manaCost,
                        CardCollectionView untappedCards, boolean artifacts, boolean creatures, Integer maxReduction) {
                    waterbendQuestions.incrementAndGet();
                    return super.chooseCardsForConvokeOrImprovise(sa, manaCost, untappedCards, artifacts, creatures, maxReduction);
                }
            });
            addCards("Island", 8, p);
            addCards("Hill Giant", others, p);
            addCard("Aang, Swift Savior", p);
            p.getCreaturesInPlay().forEach(c -> c.setSickness(false));
        }
        game.getPhaseHandler().devModeSet(phase, game.getPlayers().get(0));
        game.getAction().checkStateEffects(true);
        waterbendQuestions.set(0);
        return game;
    }

    private int questionsToPredictBlocks(int others) {
        Game game = boardWithWaterbenders(others, PhaseType.UPKEEP);
        ComputerUtilCard.getLikelyBlockers(game.getPlayers().get(1), null);
        return waterbendQuestions.get();
    }

    private int questionsToAttack(int others) {
        Game game = boardWithWaterbenders(others, PhaseType.COMBAT_DECLARE_ATTACKERS);
        Player attacker = game.getPlayers().get(0);
        new AiAttackController(attacker).declareAttackers(new Combat(attacker));
        return waterbendQuestions.get();
    }

    @Test
    public void blockPredictionAsksOncePerTransformingCreature() {
        AssertJUnit.assertEquals(1, questionsToPredictBlocks(2));
        AssertJUnit.assertEquals(1, questionsToPredictBlocks(6));
    }

    @Test
    public void attackDecisionAsksOncePerTransformingCreature() {
        AssertJUnit.assertEquals(2, questionsToAttack(2));
        AssertJUnit.assertEquals(2, questionsToAttack(6));
    }

    @Test
    public void nextPredictionAsksAgain() {
        Game game = boardWithWaterbenders(2, PhaseType.UPKEEP);
        Player attacker = game.getPlayers().get(0);
        Card aang = findCardWithName(game, "Aang, Swift Savior");
        AssertJUnit.assertEquals(attacker, aang.getController());
        AssertJUnit.assertNotSame(aang, ComputerUtilCombat.canTransform(aang));

        attacker.getLandsInPlay().forEach(land -> land.setTapped(true));

        AssertJUnit.assertSame(aang, ComputerUtilCombat.canTransform(aang));
    }

    @Test
    public void samePredictionAsksAgainWhenAnAttackerJoins() {
        Game game = boardWithWaterbenders(2, PhaseType.COMBAT_DECLARE_ATTACKERS);
        Player attacker = game.getPlayers().get(0);
        Card aang = findCardWithName(game, "Aang, Swift Savior");
        Combat combat = new Combat(attacker);
        game.getPhaseHandler().setCombat(combat);

        TransformPayments.remember(() -> {
            AssertJUnit.assertNotSame(aang, ComputerUtilCombat.canTransform(aang));
            attacker.getLandsInPlay().forEach(land -> land.setTapped(true));
            AssertJUnit.assertNotSame(aang, ComputerUtilCombat.canTransform(aang)); // remembered

            combat.addAttacker(findCardWithName(game, "Hill Giant"), game.getPlayers().get(1));

            AssertJUnit.assertSame(aang, ComputerUtilCombat.canTransform(aang));
            return null;
        });
    }
}
