package forge.ai;

import forge.card.CardAiHints;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import org.testng.AssertJUnit;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.Test;

import java.util.List;

/** The switch that lets the AI play cards marked AI:RemoveDeck:All, such as Pangosaur. */
public class AiIgnoreRemoveDeckTest extends AITest {

    @AfterMethod(alwaysRun = true)
    public void switchOff() {
        CardAiHints.setIgnoreRemoveDeckAll(false);
    }

    private boolean aiCastsPangosaur() {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN2, ai); // the AI casts such a creature after combat
        addCards("Forest", 4, ai);
        Card pangosaur = addCardToZone("Pangosaur", ai, ZoneType.Hand);
        List<SpellAbility> plays = ((PlayerControllerAi) ai.getController()).getAi().chooseSpellAbilityToPlay();
        return plays != null && plays.stream().anyMatch(sa -> sa.getHostCard() == pangosaur);
    }

    @Test
    public void markedCardStaysInHandByDefault() {
        AssertJUnit.assertFalse(aiCastsPangosaur());
    }

    @Test
    public void switchLetsTheAiCastAMarkedCard() {
        CardAiHints.setIgnoreRemoveDeckAll(true);
        AssertJUnit.assertTrue(aiCastsPangosaur());
    }
}
