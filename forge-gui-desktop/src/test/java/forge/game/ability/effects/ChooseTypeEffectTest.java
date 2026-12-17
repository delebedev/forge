package forge.game.ability.effects;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

import java.util.List;

import org.testng.annotations.Test;

import com.google.common.collect.Lists;

import forge.ai.AITest;
import forge.game.Game;
import forge.game.ability.AbilityUtils;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

public class ChooseTypeEffectTest extends AITest {

    @Test
    public void banescaleSerpentEntersWhenTheLibraryHoldsNoCreature() {
        Game game = initAndCreateGame();
        Player opponent = game.getPlayers().get(0);
        Player caster = game.getPlayers().get(1);
        addLibraryCards("Island", 3, opponent);

        Card serpent = resolveFromHand(game, "Banescale Serpent", caster);

        assertTrue(serpent.isInZone(ZoneType.Battlefield));
        assertFalse(serpent.hasAnyNotedType());
    }

    @Test
    public void aTypeAlreadyNotedForAnotherOpponentIsNotedOnce() {
        Game game = initAndCreateThreePlayerGame();
        Player caster = game.getPlayers().get(1);
        for (Player p : game.getPlayers()) {
            if (p != caster) {
                addLibraryCards("Grizzly Bears", 2, p);
            }
        }

        Card serpent = resolveFromHand(game, "Banescale Serpent", caster);

        assertTrue(serpent.isInZone(ZoneType.Battlefield));
        assertEquals(Lists.newArrayList(serpent.getNotedTypes()), List.of("Bear"));
    }

    private void addLibraryCards(String name, int count, Player p) {
        for (int i = 0; i < count; i++) {
            addCardToZone(name, p, ZoneType.Library);
        }
    }

    private Card resolveFromHand(Game game, String name, Player p) {
        Card card = addCardToZone(name, p, ZoneType.Hand);
        SpellAbility sa = card.getFirstSpellAbility();
        sa.setActivatingPlayer(p);
        AbilityUtils.resolve(sa);
        game.getAction().checkStateEffects(true);
        return game.getCardState(card);
    }
}
