package forge.game.ability.effects;

import org.testng.annotations.Test;

import forge.ai.AITest;
import forge.ai.PlayerControllerAi;
import forge.game.Game;
import forge.game.ability.AbilityUtils;
import forge.game.card.Card;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.player.PlayerActionConfirmMode;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

import static junit.framework.Assert.assertEquals;

/**
 * Pain's Reward: each player may top the high bid by any amount, not only by one to nine.
 */
public class BidLifeEffectTest extends AITest {

    @Test
    public void aRaiseCanTopTheHighBidByMoreThanNine() {
        Game game = initAndCreateGame();
        Player bidder = game.getPlayers().get(1);
        Player opponent = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, bidder);
        bidder.setLife(40, null);
        opponent.setLife(40, null);
        bidder.dangerouslySetController(new PlayerControllerAi(game, bidder, bidder.getLobbyPlayer()) {
            @Override
            public Integer announceRequirements(SpellAbility ability, int min, int max, String title) {
                return 1;
            }

            @Override
            public boolean confirmBidAction(SpellAbility ability, PlayerActionConfirmMode mode, String message, int bid, Player winner) {
                return !winner.equals(bidder);
            }

            @Override
            public int chooseNumber(SpellAbility ability, String title, int min, int max) {
                return Math.min(20, max);
            }
        });
        Card reward = addCardToZone("Pain's Reward", bidder, ZoneType.Hand);
        game.getAction().checkStateEffects(true);
        SpellAbility sa = reward.getFirstSpellAbility();
        sa.setActivatingPlayer(bidder);
        AbilityUtils.resolve(sa);

        // The opening bid is 1, the opponent tops it by 1, the bidder tops 2 by 20 and the bid of 22 stands.
        assertEquals(18, bidder.getLife());
        assertEquals(40, opponent.getLife());
    }
}
