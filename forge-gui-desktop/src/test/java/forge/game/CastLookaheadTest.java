package forge.game;

import java.util.List;

import org.testng.AssertJUnit;
import org.testng.annotations.Test;

import forge.ai.AITest;
import forge.card.CardStateName;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

public class CastLookaheadTest extends AITest {

    @Test
    public void onlyEffectsThatChangeCastingNeedALookAtTheStack() {
        Game game = initAndCreateGame();
        Player p = game.getPlayers().get(1);
        addCard("Thrumming Stone", p); // ripple
        addCard("Maelstrom Nexus", p); // cascade
        AssertJUnit.assertFalse(CastLookahead.canStaticsChangeHowToCast(game));

        Card typeChanger = addCard("Ornithopter", p);
        typeChanger.addStaticAbility("Mode$ Continuous | Affected$ Permanent.nonLand+YouCtrl | AffectedZone$ Battlefield,Stack | AddType$ Enchantment");
        AssertJUnit.assertTrue("the type can change the cost", CastLookahead.canStaticsChangeHowToCast(game));
        game.getAction().exile(typeChanger, null, null);
        AssertJUnit.assertFalse(CastLookahead.canStaticsChangeHowToCast(game));

        addCard("Henzie \"Toolbox\" Torre", p); // blitz
        AssertJUnit.assertTrue(CastLookahead.canStaticsChangeHowToCast(game));
    }

    @Test
    public void anEffectOnOneFormOfACardTellsItsFormsApart() {
        checkAdventure(null, false, 0);
        // it applies to the card in the graveyard, whose flashback its adventure keeps
        checkAdventure("Creature.YouOwn", true, 1);
        // it applies to the adventure only
        checkAdventure("Instant.YouOwn", true, 1);
    }

    private void checkAdventure(String flashbackFor, boolean apart, int options) {
        Game game = initAndCreateGame();
        Player p = game.getPlayers().get(1);
        Card giant = addCardToZone("Bonecrusher Giant", p, ZoneType.Graveyard);
        if (flashbackFor != null) {
            addCard("Ornithopter", p).addStaticAbility("Mode$ Continuous | Affected$ " + flashbackFor
                    + " | AffectedZone$ Graveyard | AddKeyword$ Flashback");
        }
        game.getAction().checkStateEffects(true);
        int keywords = giant.getKeywords().size();
        SpellAbility stomp = giant.getState(CardStateName.Secondary).getFirstSpellAbility();
        stomp.setActivatingPlayer(p);

        AssertJUnit.assertEquals(apart, CastLookahead.canStaticsTellApart(game, stomp.getAlternateHost(giant), giant));
        List<SpellAbility> found = GameActionUtil.getAlternativeCosts(stomp, p, false);
        AssertJUnit.assertEquals(options, found.size());
        AssertJUnit.assertEquals("the card itself is unchanged", keywords, giant.getKeywords().size());
    }
}
