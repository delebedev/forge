package forge.ai;

import org.testng.Assert;
import org.testng.annotations.Test;

import forge.game.Game;
import forge.game.card.Card;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

public class ReplaySpellTargetTest extends AITest {
    @Test
    public void flashbackRecoupWithAnotherRecoupInTheGraveyard() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(1);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        for (int i = 0; i < 8; i++) {
            addCard("Mountain", ai);
        }
        for (int i = 0; i < 5; i++) {
            addCardToZone("Island", ai, ZoneType.Library);
        }
        final Card draw = addCardToZone("Wheel of Fortune", ai, ZoneType.Graveyard);
        final Card other = addCardToZone("Recoup", ai, ZoneType.Graveyard);
        final Card recoup = addCardToZone("Recoup", ai, ZoneType.Graveyard);
        final SpellAbility flashback = recoup.getAllPossibleAbilities(ai, false).stream()
                .filter(SpellAbility::isFlashback).findFirst().orElseThrow();
        flashback.setActivatingPlayer(ai);

        final AiController controller = ((PlayerControllerAi) ai.getController()).getAi();
        controller.canPlaySa(flashback);
        final Card target = flashback.getTargets().getFirstTargetedCard();
        Assert.assertTrue(target == null || target == draw || target == other);
    }
}
