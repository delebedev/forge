package forge.ai;

import forge.game.Game;
import forge.game.ability.AbilityFactory;
import forge.game.ability.AbilityUtils;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import org.testng.AssertJUnit;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class AiReanimationAuraTest extends AITest {

    // the sub-ability of each card that leads to its "attach to the remembered creature" step
    @DataProvider
    public Object[][] reanimationAuras() {
        return new Object[][] { { "Necromancy", "Aurify" }, { "Animate Dead", "DBAnimate" }, { "Dance of the Dead", "DBAnimate" } };
    }

    // A card keeps what it remembered when it dies, so the returned creature card can remember a player.
    @Test(dataProvider = "reanimationAuras")
    public void attachesToTheReturnedCreatureThatRemembersAPlayer(String name, String attachChain) {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);
        Card dead = addCard("Runeclaw Bear", ai);
        dead.addRemembered(ai.getOpponents().get(0));
        dead = game.getAction().moveToGraveyard(dead, null);
        Card aura = addCard(name, ai);
        Card returned = game.getAction().moveToPlay(dead, ai, null, null);
        aura.addRemembered(returned);

        SpellAbility sa = AbilityFactory.getAbility(aura, attachChain);
        sa.setActivatingPlayer(ai);
        AbilityUtils.resolve(sa);

        AssertJUnit.assertEquals(returned, aura.getAttachedTo());
        AssertJUnit.assertEquals(ZoneType.Battlefield, aura.getZone().getZoneType());
    }
}
