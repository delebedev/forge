package forge.ai.ability;

import forge.ai.AITest;
import forge.ai.AiPlayDecision;
import forge.ai.PlayerControllerAi;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.card.CounterEnumType;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import org.testng.AssertJUnit;
import org.testng.annotations.Test;

import java.util.List;

/** An activated ability that only chooses cards for what follows does nothing when nothing can be chosen. */
public class ChooseCardAiTest extends AITest {

    private Game game;
    private Player ai;

    private void setUp(final PhaseType phase) {
        game = initAndCreateGame();
        ai = game.getPlayers().get(1);
        for (final Player p : game.getPlayers()) {
            for (int i = 0; i < 10; i++) {
                addCardToZone("Island", p, ZoneType.Library);
            }
        }
        game.getPhaseHandler().devModeSet(phase, ai);
    }

    private AiPlayDecision decision(final Card host) {
        final SpellAbility sa = host.getSpellAbilities().stream()
                .filter(s -> s.isActivatedAbility()).findFirst().orElseThrow();
        sa.setActivatingPlayer(ai);
        return ((PlayerControllerAi) ai.getController()).getAi().canPlaySa(sa);
    }

    @Test
    public void akiriWithNoEquippedCreatureIsNotActivatedInUpkeep() {
        setUp(PhaseType.UPKEEP);
        final Card akiri = addCard("Akiri, Fearless Voyager", ai);
        addCards("Plains", 3, ai);
        game.getAction().checkStateEffects(true);

        final List<SpellAbility> chosen = ((PlayerControllerAi) ai.getController()).chooseSpellAbilityToPlay();
        AssertJUnit.assertTrue("the AI chose " + chosen, chosen == null || chosen.isEmpty());
        AssertJUnit.assertEquals(AiPlayDecision.CantPlayAi, decision(akiri));
    }

    @Test
    public void akiriWithAnEquippedCreatureIsStillPlayable() {
        setUp(PhaseType.MAIN2);
        final Card akiri = addCard("Akiri, Fearless Voyager", ai);
        final Card bear = addCard("Grizzly Bears", ai);
        addCard("Short Sword", ai).attachToEntity(bear, null);
        addCards("Plains", 3, ai);
        game.getAction().checkStateEffects(true);

        AssertJUnit.assertNotSame(AiPlayDecision.CantPlayAi, decision(akiri));
    }

    @Test
    public void holographicDoubleDoesNotChooseTheCardItExiles() {
        // its cost exiles it from hand, so alone in hand it has no creature card to choose
        setUp(PhaseType.MAIN2);
        final Card dbl = addCardToZone("Holographic Double", ai, ZoneType.Hand);
        addCards("Island", 3, ai);
        AssertJUnit.assertEquals(AiPlayDecision.CantPlayAi, decision(dbl));
        addCardToZone("Hill Giant", ai, ZoneType.Hand);
        AssertJUnit.assertNotSame(AiPlayDecision.CantPlayAi, decision(dbl));
    }

    @Test
    public void aLoyaltyGainIsWorthItWithNothingToChoose() {
        // Garruk, Wrath of the Wilds' +1 chooses a creature card in hand; with none it still gains loyalty
        setUp(PhaseType.MAIN2);
        final Card garruk = addCard("Garruk, Wrath of the Wilds", ai);
        garruk.setCounters(CounterEnumType.LOYALTY, 3);
        AssertJUnit.assertNotSame(AiPlayDecision.CantPlayAi, decision(garruk));
    }
}
