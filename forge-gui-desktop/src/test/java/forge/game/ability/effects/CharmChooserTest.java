package forge.game.ability.effects;

import forge.ai.AITest;
import forge.ai.PlayerControllerAi;
import forge.game.Game;
import forge.game.GameEntity;
import forge.game.card.Card;
import forge.game.phase.PhaseType;
import forge.game.player.DelayedReveal;
import forge.game.player.PlaySpellAbility;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import forge.util.collect.FCollectionView;
import org.testng.AssertJUnit;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public class CharmChooserTest extends AITest {
    @DataProvider
    public Object[][] opponentChoosesModes() {
        return new Object[][] { { "Misfortune" }, { "Fatal Lore" }, { "Library of Lat-Nam" } };
    }

    @Test(dataProvider = "opponentChoosesModes")
    public void castIsCancelledWhenNoOpponentIsNamed(String name) {
        Game game = initAndCreateThreePlayerGame();
        Player caster = game.getPlayers().get(1);
        Card spell = addCardToZone(name, caster, ZoneType.Hand);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, caster);
        AtomicInteger asked = new AtomicInteger();
        PlayerControllerAi backsOut = new PlayerControllerAi(game, caster, caster.getLobbyPlayer()) {
            @Override
            public <T extends GameEntity> T chooseSingleEntityForEffect(FCollectionView<T> options,
                    DelayedReveal delayedReveal, SpellAbility ability, String title, boolean isOptional,
                    Player relatedPlayer, Map<String, Object> params) {
                asked.incrementAndGet();
                return null;
            }
        };

        AtomicBoolean cast = new AtomicBoolean(true);
        caster.runWithController(() -> cast.set(PlaySpellAbility.playSpellAbility(
                backsOut, caster, spell.getFirstSpellAbility())), backsOut);

        AssertJUnit.assertEquals(1, asked.get());
        AssertJUnit.assertFalse(cast.get());
        AssertJUnit.assertTrue(spell.isInZone(ZoneType.Hand));
        AssertJUnit.assertTrue(game.getStack().isEmpty());
    }
}
