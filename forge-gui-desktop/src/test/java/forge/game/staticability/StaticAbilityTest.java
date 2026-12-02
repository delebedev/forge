package forge.game.staticability;

import static org.testng.AssertJUnit.assertFalse;
import static org.testng.AssertJUnit.assertNull;

import org.testng.annotations.Test;

import forge.ai.AITest;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.player.Player;

public class StaticAbilityTest extends AITest {

    @Test
    public void extraTurnConditionIsUnmetBeforeTheFirstTurn() {
        final Game game = createGameBeforeFirstTurn();
        final Player player = game.getPlayers().get(0);
        // Medomai the Ageless: "can't attack during extra turns" (Condition$ ExtraTurn).
        final Card medomai = addCard("Medomai the Ageless", player);
        final StaticAbility cantAttack = medomai.getStaticAbilities().getFirst();

        assertNull(game.getPhaseHandler().getPlayerTurn());
        assertFalse(cantAttack.checkConditions());
    }
}
