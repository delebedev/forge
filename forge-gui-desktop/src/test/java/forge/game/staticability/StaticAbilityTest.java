package forge.game.staticability;

import static org.testng.AssertJUnit.assertFalse;
import static org.testng.AssertJUnit.assertNull;
import static org.testng.AssertJUnit.assertTrue;

import org.testng.annotations.Test;

import forge.ai.AITest;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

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

    // Casting a card is not an ability it can lose, so Karador's permission still applies.
    @Test
    public void creatureWithoutAbilitiesCanStillBeCastFromTheGraveyard() {
        final Game game = initAndCreateGame();
        final Player player = game.getPlayers().get(1);
        addCard("Karador, Ghost Chieftain", player);
        addCard("Yixlid Jailer", player);
        final Card bears = addCardToZone("Grizzly Bears", player, ZoneType.Graveyard);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, player);
        game.getAction().checkStateEffects(true);

        assertTrue(bears.getAllPossibleAbilities(player, true).stream().anyMatch(SpellAbility::isSpell));
    }

    @Test
    public void cardWithoutAbilitiesHasNoCleave() {
        final Game game = initAndCreateGame();
        final Player player = game.getPlayers().get(1);
        final Card peril = addCardToZone("Path of Peril", player, ZoneType.Graveyard);
        assertTrue(peril.getSpellAbilities().anyMatch(sa -> sa.isSpell() && !sa.isBasicSpell()));
        addCard("Yixlid Jailer", player);
        game.getAction().checkStateEffects(true);

        assertTrue(peril.getSpellAbilities().anyMatch(SpellAbility::isBasicSpell));
        assertFalse(peril.getSpellAbilities().anyMatch(sa -> !sa.isBasicSpell()));
    }

    @Test
    public void cardWithoutAbilitiesHasNoAftermath() {
        final Game game = initAndCreateGame();
        final Player player = game.getPlayers().get(1);
        final Card startFinish = addCardToZone("Start // Finish", player, ZoneType.Graveyard);
        game.getAction().checkStateEffects(true);
        assertTrue(startFinish.getSpellAbilities().anyMatch(SpellAbility::isAftermath));
        addCard("Yixlid Jailer", player);
        game.getAction().checkStateEffects(true);

        assertFalse(startFinish.getSpellAbilities().anyMatch(SpellAbility::isAftermath));
    }
}
