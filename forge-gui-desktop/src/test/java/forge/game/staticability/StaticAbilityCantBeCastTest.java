package forge.game.staticability;

import forge.ai.AITest;
import forge.ai.ComputerUtil;
import forge.ai.ComputerUtilAbility;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import org.testng.AssertJUnit;
import org.testng.annotations.Test;

public class StaticAbilityCantBeCastTest extends AITest {
    @Test
    public void codieProhibitsMysticButNotFog() {
        Game game = initAndCreateGame();
        Player player = game.getPlayers().get(1);
        Card codie = addCard("Codie, Vociferous Codex", player);

        assertProhibition(spellInHand("Elvish Mystic", player), prohibitionOn(codie));
        assertProhibition(spellInHand("Fog", player), null);
    }

    @Test
    public void ruleOfLawProhibitsOnlyAfterTheFirstCast() {
        Game game = initAndCreateGame();
        Player player = game.getPlayers().get(1);
        Card rule = addCard("Rule of Law", game.getPlayers().get(0));
        addCards("Forest", 2, player);
        SpellAbility first = spellInHand("Fog", player);
        SpellAbility second = spellInHand("Fog", player);

        assertProhibition(first, null);
        assertProhibition(second, null);
        AssertJUnit.assertTrue(ComputerUtil.handlePlayingSpellAbility(player, first, null));
        AssertJUnit.assertEquals(1, game.getStack().getSpellCardsCastThisTurn().size());
        assertProhibition(second, prohibitionOn(rule));
    }

    private SpellAbility spellInHand(String name, Player player) {
        SpellAbility spell = addCardToZone(name, player, ZoneType.Hand).getFirstSpellAbility();
        spell.setActivatingPlayer(player);
        return spell;
    }

    private static StaticAbility prohibitionOn(Card card) {
        return card.getStaticAbilities().stream()
                .filter(ability -> ability.checkConditions(StaticAbilityMode.CantBeCast))
                .findFirst().orElseThrow();
    }

    private static void assertProhibition(SpellAbility spell, StaticAbility expected) {
        Player player = spell.getActivatingPlayer();
        Card host = ComputerUtilAbility.asCastFromCurrentZone(spell.getHostCard());
        AssertJUnit.assertSame(expected, StaticAbilityCantBeCast.getCastProhibition(spell, host, player));
        AssertJUnit.assertSame(spell, host.getCastSA());
        AssertJUnit.assertEquals(expected != null, StaticAbilityCantBeCast.cantBeCastAbility(spell, host, player));
        AssertJUnit.assertEquals(expected == null, ComputerUtilAbility.checkRestrictions(spell, player));
    }
}
