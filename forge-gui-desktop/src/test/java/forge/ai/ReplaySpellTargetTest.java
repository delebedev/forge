package forge.ai;

import java.util.List;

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
    public void flashbackCanConsiderAnotherCopyInTheGraveyard() {
        checkFlashbackChoice(true);
    }

    @Test
    public void flashbackChoosesAnOrdinarySpell() {
        checkFlashbackChoice(false);
    }

    private void checkFlashbackChoice(boolean anotherCopy) {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(1);
        final Player opponent = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.END_OF_TURN, opponent);
        addCard("Mountain", ai);
        addCard("Island", ai);
        for (int i = 0; i < 5; i++) {
            addCardToZone("Island", ai, ZoneType.Library);
        }
        final Card drawSpell = addCardToZone("Ancestral Recall", ai, ZoneType.Graveyard);
        final Card replay = anotherCopy ? addCardToZone("Flashback", ai, ZoneType.Graveyard) : null;
        final Card flashback = addCardToZone("Flashback", ai, anotherCopy ? ZoneType.Graveyard : ZoneType.Hand);
        final SpellAbility spell;
        if (anotherCopy) {
            flashback.addChangedCardKeywords(List.of("Flashback:R"), null, false, game.getNextTimestamp(), null);
            spell = flashback.getAllPossibleAbilities(ai, false).stream()
                    .filter(SpellAbility::isFlashback).findFirst().orElseThrow();
        } else {
            spell = flashback.getFirstSpellAbility();
        }
        spell.setActivatingPlayer(ai);

        final AiController controller = ((PlayerControllerAi) ai.getController()).getAi();
        Assert.assertEquals(controller.canPlaySa(spell), AiPlayDecision.WillPlay);
        final Card target = spell.getTargets().getFirstTargetedCard();
        Assert.assertTrue(target == drawSpell || (replay != null && target == replay), "Flashback must choose a playable graveyard spell");
    }
}
