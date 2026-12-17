package forge.game.ability.effects;

import static org.testng.Assert.assertTrue;

import java.util.List;
import java.util.Map;

import org.testng.annotations.Test;

import forge.ai.AITest;
import forge.ai.PlayerControllerAi;
import forge.game.Game;
import forge.game.ability.AbilityUtils;
import forge.game.card.Card;
import forge.game.player.PlaySpellAbility;
import forge.game.player.Player;
import forge.game.player.PlayerActionConfirmMode;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

public class DiscoverEffectTest extends AITest {

    @Test
    public void discoveredCardThatIsNotCastGoesToHand() {
        Game game = initAndCreateGame();
        Player p = game.getPlayers().get(1);
        // choose to cast the discovered card, then cast it the way the human controller does
        p.dangerouslySetController(new PlayerControllerAi(game, p, p.getLobbyPlayer()) {
            @Override
            public boolean confirmAction(SpellAbility sa, PlayerActionConfirmMode mode, String message, List<String> options, Card cardToShow, Map<String, Object> params) {
                return true;
            }
            @Override
            public boolean playSaFromPlayEffect(SpellAbility tgtSA) {
                return PlaySpellAbility.playSpellAbility(this, player, tgtSA);
            }
        });
        // no creature to target, so the cast fails
        Card murder = addCardToZone("Murder", p, ZoneType.Library);

        Card lode = addCardToZone("Hit the Mother Lode", p, ZoneType.Hand);
        SpellAbility sa = lode.getFirstSpellAbility();
        sa.setActivatingPlayer(p);
        AbilityUtils.resolve(sa);

        assertTrue(game.getCardState(murder).isInZone(ZoneType.Hand));
    }
}
