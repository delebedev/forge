package forge.ai.ability;

import org.testng.annotations.Test;

import forge.ai.AITest;
import forge.ai.AiPlayDecision;
import forge.ai.PlayerControllerAi;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

import static org.testng.AssertJUnit.assertNotNull;

/**
 * Weighing a copy of the spell on top of the stack runs that spell's own AI, which can weigh the copy spell
 * again: a ritual mode tests every spell in hand, the copy spell included, against the top of the stack.
 */
public class CopySpellAbilityAiTest extends AITest {

    @Test(timeOut = 120000)
    public void weighingACopyOfARitualCharmEnds() {
        Game game = initAndCreateGame();
        Player opp = game.getPlayers().get(0);
        Player ai = game.getPlayers().get(1);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN2, ai);
        addCards("Mountain", 5, ai);
        Card reverberate = addCardToZone("Reverberate", ai, ZoneType.Hand);
        for (int i = 0; i < 4; i++) {
            addCardToZone("Island", opp, ZoneType.Hand);
        }

        // a charm with a ritual mode on the stack: its mana mode asks whether the extra mana casts anything in hand
        Card will = addCardToZone("Jeska's Will", opp, ZoneType.Hand);
        opp.getZone(ZoneType.Hand).remove(will);
        SpellAbility charm = will.getFirstSpellAbility();
        charm.setActivatingPlayer(opp);
        game.getStack().add(charm);

        SpellAbility copy = reverberate.getFirstSpellAbility();
        copy.setActivatingPlayer(ai);
        // before the guard this asked about Reverberate, then the charm's copy, then Reverberate again, until the stack overflowed
        AiPlayDecision decision = ((PlayerControllerAi) ai.getController()).getAi().canPlaySa(copy);
        assertNotNull(decision);
    }
}
