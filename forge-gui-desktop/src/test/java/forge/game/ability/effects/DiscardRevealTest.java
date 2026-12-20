package forge.game.ability.effects;

import forge.ai.AITest;
import forge.game.Game;
import forge.game.ability.AbilityUtils;
import forge.game.card.CardCollection;
import forge.game.card.CardCollectionView;
import forge.game.card.CardView;
import forge.game.phase.PhaseType;
import forge.game.player.DelayedReveal;
import forge.game.player.Player;
import forge.game.player.PlayerView;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import forge.gamesimulationtests.util.PlayerControllerForTests;
import org.testng.annotations.Test;

import java.util.List;

import static org.testng.Assert.assertEquals;

public class DiscardRevealTest extends AITest {

    /** Counts each time the hand is disclosed to this player: a reveal, or a discard choice that shows it. */
    private static final class CountingController extends PlayerControllerForTests {
        int disclosures;

        CountingController(final Game game, final Player player) {
            super(game, player, player.getLobbyPlayer());
        }

        @Override
        public void reveal(final CardCollectionView cards, final ZoneType zone, final Player owner, final String messagePrefix, final boolean addSuffix) {
            disclosures++;
        }

        @Override
        public void reveal(final List<CardView> cards, final ZoneType zone, final PlayerView owner, final String messagePrefix, final boolean addSuffix) {
            disclosures++;
        }

        @Override
        public CardCollection chooseCardsToDiscardFrom(final Player discarder, final SpellAbility sa, final CardCollection valid,
                final int min, final int max, final DelayedReveal delayedReveal) {
            if (delayedReveal != null) {
                disclosures++;
            }
            return super.chooseCardsToDiscardFrom(discarder, sa, valid, min, max, delayedReveal);
        }
    }

    private int disclosuresToCaster(final String... opponentHand) {
        final Game game = initAndCreateGame();
        final Player p = game.getPlayers().get(0);
        final Player opponent = game.getPlayers().get(1);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, p);
        for (final String name : opponentHand) {
            addCardToZone(name, opponent, ZoneType.Hand);
        }
        final CountingController controller = new CountingController(game, p);
        p.dangerouslySetController(controller);

        final SpellAbility sa = addCardToZone("Thoughtseize", p, ZoneType.Hand).getFirstSpellAbility();
        sa.setActivatingPlayer(p);
        sa.getTargets().add(opponent);
        game.getStack().freezeStack(sa);
        AbilityUtils.resolve(sa);
        game.getStack().unfreezeStack();
        return controller.disclosures;
    }

    @Test
    public void casterSeesALandsOnlyHandOnce() {
        // nothing may be discarded, so the choice shows the hand and nothing else reveals it
        assertEquals(disclosuresToCaster("Forest", "Island"), 1);
    }

    @Test
    public void casterSeesAHandWithAChoiceOnce() {
        assertEquals(disclosuresToCaster("Forest", "Grizzly Bears"), 1);
    }
}
