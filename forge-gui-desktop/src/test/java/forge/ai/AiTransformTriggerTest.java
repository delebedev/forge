package forge.ai;

import forge.card.mana.ManaCost;
import forge.card.mana.ManaCostShard;
import forge.game.Game;
import forge.game.ability.AbilityFactory;
import forge.game.card.Card;
import forge.game.card.CardCollectionView;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import org.testng.AssertJUnit;
import org.testng.annotations.Test;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

public class AiTransformTriggerTest extends AITest {

    @Test
    public void mandatoryTransformResolvesWithoutPredictingCombat() {
        Game game = initAndCreateGame();
        // Each question about waterbend predicts all blocks once more.
        AtomicInteger waterbendQuestions = new AtomicInteger();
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
            addCard("Hill Giant", p);
            addCard("Aang, Swift Savior", p); // Waterbend {8}: Transform Aang.
        }
        Player ai = game.getPlayers().get(1);
        Card aang = addCard("Aang, at the Crossroads", ai);
        game.getPhaseHandler().devModeSet(PhaseType.UPKEEP, ai);
        game.getAction().checkStateEffects(true);
        SpellAbility transform = AbilityFactory.getAbility(aang, "TrigTransform");
        transform.setActivatingPlayer(ai);

        AssertJUnit.assertTrue(((PlayerControllerAi) ai.getController()).getAi().doTrigger(transform, true));

        AssertJUnit.assertEquals(0, waterbendQuestions.get());
    }
}
