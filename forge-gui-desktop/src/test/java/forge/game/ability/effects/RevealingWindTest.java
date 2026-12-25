package forge.game.ability.effects;

import forge.ai.AITest;
import forge.ai.AiPlayDecision;
import forge.ai.PlayerControllerAi;
import forge.game.Game;
import forge.game.ability.AbilityUtils;
import forge.game.card.Card;
import forge.game.card.CardCollection;
import forge.game.card.CardCollectionView;
import forge.game.card.CardView;
import forge.game.combat.Combat;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.player.PlayerView;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import forge.gamesimulationtests.util.PlayerControllerForTests;
import org.testng.annotations.Test;

import java.util.List;
import java.util.Map;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

/**
 * Revealing Wind lets its caster look at each face-down attacker or blocker once, or at none,
 * and then finishes resolving.
 */
public class RevealingWindTest extends AITest {

    /** A player who picks as many creatures as offered, or none, and counts what is shown. */
    private static final class Chooser extends PlayerControllerForTests {
        private final boolean declines;
        int looked;

        Chooser(final Game game, final Player player, final boolean declines) {
            super(game, player, player.getLobbyPlayer());
            this.declines = declines;
        }

        @Override
        public CardCollectionView chooseCardsForEffect(final CardCollectionView sourceList, final SpellAbility sa,
                final String title, final int min, final int max, final boolean isOptional, final Map<String, Object> params) {
            if (declines) {
                assertTrue(isOptional, "looking is optional");
                return new CardCollection();
            }
            final CardCollection chosen = new CardCollection();
            for (int i = 0; i < Math.min(max, sourceList.size()); i++) {
                chosen.add(sourceList.get(i));
            }
            return chosen;
        }

        @Override
        public void reveal(final CardCollectionView cards, final ZoneType zone, final Player owner, final String messagePrefix, final boolean addSuffix) {
            looked += cards.size();
        }

        @Override
        public void reveal(final List<CardView> cards, final ZoneType zone, final PlayerView owner, final String messagePrefix, final boolean addSuffix) {
            looked += cards.size();
        }
    }

    private Card faceDownCreature(final Player p) {
        final Card c = addCard("Runeclaw Bear", p);
        c.turnFaceDown(true);
        return c;
    }

    /** A face-down attacker, optionally blocked by a face-down creature of the caster, who then casts the spell. */
    private void resolveWind(final Game game, final boolean withBlocker) {
        final Player attacker = game.getPlayers().get(1);
        final Player caster = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.COMBAT_DECLARE_BLOCKERS, attacker);
        final Card attacking = faceDownCreature(attacker);
        final Combat combat = new Combat(attacker);
        combat.addAttacker(attacking, caster);
        if (withBlocker) {
            combat.addBlocker(attacking, faceDownCreature(caster));
        }
        game.getPhaseHandler().setCombat(combat);
        final Card wind = addCardToZone("Revealing Wind", caster, ZoneType.Hand);
        game.getAction().checkStateEffects(true);

        final SpellAbility sa = wind.getFirstSpellAbility();
        sa.setActivatingPlayer(caster);
        AbilityUtils.resolve(sa);
    }

    private int creaturesLookedAt(final boolean withBlocker, final boolean declines) {
        final Game game = initAndCreateGame();
        final Player caster = game.getPlayers().get(0);
        final Chooser chooser = new Chooser(game, caster, declines);
        caster.dangerouslySetController(chooser);
        resolveWind(game, withBlocker);
        return chooser.looked;
    }

    @Test(timeOut = 10000)
    public void anAiStillCastsItAgainstLethalDamage() {
        final Game game = initAndCreateGame();
        final Player attacker = game.getPlayers().get(1);
        final Player caster = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.COMBAT_DECLARE_BLOCKERS, attacker);
        final Combat combat = new Combat(attacker);
        combat.addAttacker(addCard("Runeclaw Bear", attacker), caster);
        game.getPhaseHandler().setCombat(combat);
        caster.setLife(2, null);
        addCards("Forest", 3, caster);
        final Card wind = addCardToZone("Revealing Wind", caster, ZoneType.Hand);
        game.getAction().checkStateEffects(true);

        final SpellAbility sa = wind.getFirstSpellAbility();
        sa.setActivatingPlayer(caster);
        assertEquals(((PlayerControllerAi) caster.getController()).getAi().canPlaySa(sa), AiPlayDecision.WillPlay);
    }

    @Test(timeOut = 10000)
    public void anAiFinishesWithOneFaceDownCreature() {
        resolveWind(initAndCreateGame(), false);
    }

    @Test(timeOut = 10000)
    public void anAiFinishesWithTwoFaceDownCreatures() {
        resolveWind(initAndCreateGame(), true);
    }

    @Test(timeOut = 10000)
    public void oneCreatureIsLookedAtOnce() {
        assertEquals(creaturesLookedAt(false, false), 1);
    }

    @Test(timeOut = 10000)
    public void eachOfTwoCreaturesIsLookedAtOnce() {
        assertEquals(creaturesLookedAt(true, false), 2);
    }

    @Test(timeOut = 10000)
    public void thePlayerMayLookAtNone() {
        assertEquals(creaturesLookedAt(true, true), 0);
    }
}
