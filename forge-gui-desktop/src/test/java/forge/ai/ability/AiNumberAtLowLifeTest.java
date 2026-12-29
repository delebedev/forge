package forge.ai.ability;

import forge.ai.AITest;
import forge.game.Game;
import forge.game.ability.AbilityFactory;
import forge.game.ability.AbilityUtils;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

import org.testng.annotations.Test;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

/** An AI asked for a number when the range it draws from would be empty. */
public class AiNumberAtLowLifeTest extends AITest {

    @Test
    public void goblinGameWithAPlayerAtOneLife() {
        Game game = initAndCreateThreePlayerGame();
        Player low = game.getPlayers().get(2);
        low.setLife(1, null);

        castGoblinGame(game);

        // everyone hides one item, so all are tied for fewest
        assertFalse(low.isInGame());
        assertEquals(game.getPlayers().size(), 2);
        for (Player p : game.getPlayers()) {
            assertEquals(p.getLife(), 9);
        }
        assertFalse(game.isGameOver());
    }

    @Test
    public void goblinGameWithAPlayerAtTwoLife() {
        Game game = initAndCreateThreePlayerGame();
        Player low = game.getPlayers().get(2);
        low.setLife(2, null);

        castGoblinGame(game);

        assertFalse(low.isInGame());
        assertFalse(game.isGameOver());
    }

    @Test
    public void goblinGameWithAPlayerKeptAliveAtNoLife() {
        Game game = initAndCreateThreePlayerGame();
        Player low = game.getPlayers().get(2);
        addCard("Platinum Angel", low);
        low.setLife(0, null);

        castGoblinGame(game);

        assertTrue(low.isInGame());
        assertEquals(low.getLife(), -1);
    }

    @Test
    public void plungeIntoDarknessWithNoLifeToPay() {
        Game game = initAndCreateThreePlayerGame();
        Player caster = game.getPlayers().get(1);
        addCard("Platinum Angel", caster);
        caster.setLife(0, null);
        Card spell = addCardToZone("Plunge into Darkness", caster, ZoneType.Hand);
        SpellAbility sa = AbilityFactory.getAbility(spell, "DBChooseNumber");
        sa.setActivatingPlayer(caster);

        AbilityUtils.resolve(sa);

        assertEquals(spell.getChosenNumber(), Integer.valueOf(0));
        assertEquals(caster.getLife(), 0);
    }

    private void castGoblinGame(Game game) {
        Player caster = game.getPlayers().get(1);
        SpellAbility sa = addCardToZone("Goblin Game", caster, ZoneType.Hand).getFirstSpellAbility();
        sa.setActivatingPlayer(caster);
        game.getStack().addAndUnfreeze(sa);
        game.getStack().resolveStack();
        game.getAction().checkStateEffects(true);
    }
}
