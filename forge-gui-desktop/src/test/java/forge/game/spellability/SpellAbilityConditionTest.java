package forge.game.spellability;

import static org.testng.AssertJUnit.assertFalse;
import static org.testng.AssertJUnit.assertNull;

import org.testng.annotations.Test;

import forge.ai.AITest;
import forge.game.Game;
import forge.game.ability.AbilityFactory;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.zone.ZoneType;

public class SpellAbilityConditionTest extends AITest {

    @Test
    public void opponentTurnConditionIsUnmetBeforeTheFirstTurn() {
        final Game game = createGameBeforeFirstTurn();
        final Player player = game.getPlayers().get(0);
        final Card host = addCardToZone("Island", player, ZoneType.Battlefield);
        final SpellAbility ability = AbilityFactory.getAbility(
                "DB$ GainLife | Defined$ You | LifeAmount$ 1 | ConditionOpponentTurn$ True", host);
        ability.setActivatingPlayer(player);

        assertNull(game.getPhaseHandler().getPlayerTurn());
        assertFalse(ability.getConditions().areMet(ability));
    }
}
