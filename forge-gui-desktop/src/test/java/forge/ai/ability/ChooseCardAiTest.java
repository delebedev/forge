package forge.ai.ability;

import forge.ai.AITest;
import forge.ai.AiPlayDecision;
import forge.ai.PlayerControllerAi;
import forge.ai.simulation.ActivationGuard;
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

    private SpellAbility activated(final Card host) {
        final SpellAbility sa = host.getSpellAbilities().stream()
                .filter(s -> s.isActivatedAbility()).findFirst().orElseThrow();
        sa.setActivatingPlayer(ai);
        return sa;
    }

    private AiPlayDecision decision(final Card host) {
        return ((PlayerControllerAi) ai.getController()).getAi().canPlaySa(activated(host));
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
    public void akiriWithAThreatenedEquippedCreatureIsPlayable() {
        setUp(PhaseType.MAIN2);
        final Card akiri = addCard("Akiri, Fearless Voyager", ai);
        final Card bear = addCard("Grizzly Bears", ai);
        addCard("Short Sword", ai).attachToEntity(bear, null);
        addCards("Plains", 3, ai);
        game.getAction().checkStateEffects(true);
        murderOnStack(bear);

        AssertJUnit.assertNotSame(AiPlayDecision.CantPlayAi, decision(akiri));
    }

    /** The threat Akiri, Fearless Voyager waits for before it protects a creature. */
    private void murderOnStack(final Card target) {
        final Player opponent = game.getPlayers().get(0);
        final SpellAbility kill = addCardToZone("Murder", opponent, ZoneType.Hand).getFirstSpellAbility();
        kill.setActivatingPlayer(opponent);
        kill.getTargets().add(target);
        game.getStack().add(kill);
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

    private Card exiledWith(final Card koh, final String name) {
        final Card c = addCardToZone(name, ai, ZoneType.Exile);
        koh.addExiledCard(c);
        c.setExiledWith(koh);
        return c;
    }

    private Card koh() {
        setUp(PhaseType.MAIN2);
        final Card koh = addCard("Koh, the Face Stealer", ai);
        ai.setLife(40, null);
        game.getAction().checkStateEffects(true);
        return koh;
    }

    /** Lets the AI play and its abilities resolve until it passes with an empty stack. */
    private void playOut() {
        for (int i = 0; i < 10; i++) {
            final List<SpellAbility> chosen = ((PlayerControllerAi) ai.getController()).chooseSpellAbilityToPlay();
            if (chosen != null && !chosen.isEmpty()) {
                chosen.forEach(sa -> ((PlayerControllerAi) ai.getController()).playChosenSpellAbility(sa));
            } else if (game.getStack().isEmpty()) {
                return;
            } else {
                game.getStack().resolveStack();
            }
        }
    }

    @Test
    public void kohPaysOnceForTheSameCard() {
        final Card koh = koh();
        final Card sorcerer = exiledWith(koh, "Prodigal Sorcerer");
        playOut();
        AssertJUnit.assertEquals(List.of(sorcerer), List.copyOf(koh.getChosenCards()));
        AssertJUnit.assertEquals(39, ai.getLife());
    }

    @Test
    public void simulationDoesNotRepeatKohsChoiceForABiggerCardWithoutAbilities() {
        // Koh picks the best card with an ability it can use, not the biggest one
        final Card koh = koh();
        koh.setChosenCards(List.of(exiledWith(koh, "Prodigal Sorcerer")));
        exiledWith(koh, "Colossal Dreadmaw");
        AssertJUnit.assertEquals("nothing-to-affect", ActivationGuard.problem(ai, activated(koh)));
    }

    @Test
    public void kohDoesNotPayAgainForTheCardItWouldChooseAnyway() {
        final Card koh = koh();
        exiledWith(koh, "Grizzly Bears");
        koh.setChosenCards(List.of(exiledWith(koh, "Shivan Dragon")));
        AssertJUnit.assertEquals(AiPlayDecision.CantPlayAi, decision(koh));
        AssertJUnit.assertEquals("nothing-to-affect", ActivationGuard.problem(ai, activated(koh)));
    }

    @Test
    public void kohPaysForABetterCardExiledLater() {
        final Card koh = koh();
        koh.setChosenCards(List.of(exiledWith(koh, "Grizzly Bears")));
        final Card dragon = exiledWith(koh, "Shivan Dragon");
        playOut();
        AssertJUnit.assertEquals(List.of(dragon), List.copyOf(koh.getChosenCards()));
        AssertJUnit.assertEquals(39, ai.getLife());
    }

    @Test
    public void aChoiceThatIsActedOnMayRepeat() {
        // Akiri protects the creature again, though it was the last one chosen
        setUp(PhaseType.MAIN2);
        final Card akiri = addCard("Akiri, Fearless Voyager", ai);
        final Card bear = addCard("Grizzly Bears", ai);
        addCard("Short Sword", ai).attachToEntity(bear, null);
        addCards("Plains", 3, ai);
        akiri.setChosenCards(List.of(bear));
        game.getAction().checkStateEffects(true);
        murderOnStack(bear);
        AssertJUnit.assertNotSame(AiPlayDecision.CantPlayAi, decision(akiri));
    }
}
