package forge.game.ability.effects;

import org.testng.annotations.Test;

import forge.ai.AITest;
import forge.game.Game;
import forge.game.ability.AbilityUtils;
import forge.game.card.Card;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;

import static junit.framework.Assert.assertEquals;

/**
 * Garth One-Eye names a card that hasn't been chosen yet and creates a copy of it. The copy
 * comes from the name chosen as the ability resolves, not from the names chosen before.
 */
public class CopyFromChosenNameTest extends AITest {

    private static final String[] NAMES =
            {"Disenchant", "Braingeyser", "Shivan Dragon", "Regrowth", "Black Lotus", "Terror"};

    private long terrorsCast(Game game) {
        return game.getStack().size();
    }

    private Game activateGarth(int namesChosenBefore) {
        Game game = initAndCreateGame();
        Player p = game.getPlayers().get(1);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, p);
        Card garth = addCard("Garth One-Eye", p);
        addCard("Swamp", p);
        addCard("Swamp", p);
        addCard("Grizzly Bears", game.getPlayers().get(0));
        for (int i = 0; i < namesChosenBefore; i++) {
            garth.addNamedCard(NAMES[i]);
        }
        game.getAction().checkStateEffects(true);
        SpellAbility sa = garth.getSpellAbilities().stream().filter(SpellAbility::isActivatedAbility).findFirst().get();
        sa.setActivatingPlayer(p);
        AbilityUtils.resolve(sa);
        return game;
    }

    @Test
    public void theLastUnchosenNameIsCopied() {
        Game game = activateGarth(5);
        assertEquals("Terror is the only name left, so it is copied and cast", 1, terrorsCast(game));
        assertEquals("Terror", game.getStack().peekAbility().getHostCard().getName());
    }

    @Test
    public void nothingIsCopiedOnceEveryNameWasChosen() {
        Game game = activateGarth(6);
        assertEquals("no name is left to choose, so there is nothing to copy", 0, terrorsCast(game));
    }
}
