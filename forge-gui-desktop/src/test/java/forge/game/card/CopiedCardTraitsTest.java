package forge.game.card;

import org.testng.AssertJUnit;
import org.testng.annotations.Test;

import forge.ai.AITest;
import forge.card.CardStateName;
import forge.game.Game;
import forge.game.player.Player;

/**
 * Reading the cached trait lists of a card that is a copy must not give it split states: the copy's states create a
 * missing state on lookup, and the Original state's lists then merge it in, repeating every ability.
 */
public class CopiedCardTraitsTest extends AITest {

    @Test
    public void aCopyKeepsOneOfEachAbility() {
        Game game = initAndCreateGame();
        Player p = game.getPlayers().get(1);
        Card warden = addCard("Soul Warden", p);
        Card anthem = addCard("Glorious Anthem", p);
        Card bears = addCard("Grizzly Bears", p);
        Card bears2 = addCard("Grizzly Bears", p);

        bears.addCloneState(CardFactory.getCloneStates(warden, bears, bears.getFirstSpellAbility()), game.getNextTimestamp());
        bears2.addCloneState(CardFactory.getCloneStates(anthem, bears2, bears2.getFirstSpellAbility()), game.getNextTimestamp());

        AssertJUnit.assertEquals(warden.getTriggers().size(), bears.getTriggers().size());
        AssertJUnit.assertEquals(warden.getTriggers().size(), bears.getTriggers().size());
        AssertJUnit.assertEquals(anthem.getStaticAbilities().size(), bears2.getStaticAbilities().size());
        AssertJUnit.assertEquals(anthem.getStaticAbilities().size(), bears2.getStaticAbilities().size());
        AssertJUnit.assertEquals(warden.getReplacementEffects().size(), bears.getReplacementEffects().size());
        AssertJUnit.assertFalse(bears.hasState(CardStateName.LeftSplit));
        AssertJUnit.assertFalse(bears2.hasState(CardStateName.RightSplit));
    }
}
