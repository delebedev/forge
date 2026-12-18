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
 * The bidder opens at 1 and the AI opponent tops it to 2; then the bidder answers each raise
 * with {@code raise}.
 */
public class BidLifeEffectTest extends AITest {

    private Player bidder;
    private Player opponent;

    private Card auction(int raise) {
        Game game = initAndCreateGame();
        bidder = game.getPlayers().get(1);
        opponent = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, bidder);
        bidder.setLife(40, null);
        opponent.setLife(40, null);
        final Player self = bidder;
        bidder.dangerouslySetController(new PlayerControllerAi(game, bidder, bidder.getLobbyPlayer()) {
            @Override
            public Integer announceRequirements(SpellAbility ability, int min, int max, String title) {
                return 1;
            }

            @Override
            public boolean confirmBidAction(SpellAbility ability, PlayerActionConfirmMode mode, String message, int bid, Player winner) {
                return !winner.equals(self);
            }

            @Override
            public int chooseNumber(SpellAbility ability, String title, int min, int max) {
                return Math.min(raise, max);
            }
        });
        Card reward = addCardToZone("Pain's Reward", bidder, ZoneType.Hand);
        game.getAction().checkStateEffects(true);
        SpellAbility sa = reward.getFirstSpellAbility();
        sa.setActivatingPlayer(bidder);
        AbilityUtils.resolve(sa);
        return reward;
    }

    @Test
    public void aRaiseCanTopTheHighBidByMoreThanNine() {
        auction(20);
        // 2 topped by 20: the bid of 22 stands.
        assertEquals(18, bidder.getLife());
        assertEquals(40, opponent.getLife());
    }

    @Test
    public void aCancelledRaiseDeclinesToBid() {
        auction(0);
        // A raise of 0 (a cancelled number) leaves the opponent's bid of 2 standing.
        assertEquals(40, bidder.getLife());
        assertEquals(38, opponent.getLife());
    }

    @Test
    public void aHugeRaiseSaturatesTheBid() {
        Card reward = auction(Integer.MAX_VALUE);
        assertEquals(Integer.MAX_VALUE, reward.getChosenNumber().intValue());
    }
}
