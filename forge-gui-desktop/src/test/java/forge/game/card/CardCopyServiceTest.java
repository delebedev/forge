package forge.game.card;

import org.testng.AssertJUnit;
import org.testng.annotations.Test;

import forge.ai.AITest;
import forge.card.CardStateName;
import forge.ai.simulation.GameSimulator;
import forge.game.Game;
import forge.game.ability.AbilityFactory;
import forge.game.ability.AbilityUtils;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

public class CardCopyServiceTest extends AITest {

    // Q, Stacking the Deck: the cast copy of Share the Spoils must let players play the cards it exiles
    @Test
    public void castCopyOfShareTheSpoilsLetsPlayersPlayExiledCards() {
        Game game = initAndCreateGame();
        Player p = game.getPlayers().get(0);
        Player opp = game.getPlayers().get(1);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, p);
        Card spoils = addCardToZone("Share the Spoils", p, ZoneType.Exile);
        addCardToZone("Grizzly Bears", p, ZoneType.Library);
        addCardToZone("Grizzly Bears", opp, ZoneType.Library);
        game.getAction().checkStateEffects(true);

        SpellAbility play = AbilityFactory.getAbility("DB$ Play | Defined$ Self | ValidSA$ Spell | WithoutManaCost$ True | Optional$ True | CopyCard$ True", spoils);
        play.setActivatingPlayer(p);
        AbilityUtils.resolve(play);
        GameSimulator.resolveStack(game, opp);
        game.getAction().checkStaticAbilities();

        Card copy = p.getCardsIn(ZoneType.Battlefield).stream()
                .filter(c -> c.getName().equals("Share the Spoils")).findFirst().orElseThrow();
        AssertJUnit.assertTrue(copy.isToken());
        Card exiled = p.getCardsIn(ZoneType.Exile).stream()
                .filter(c -> c.getName().equals("Grizzly Bears")).findFirst().orElseThrow();
        AssertJUnit.assertEquals(copy, exiled.getExiledWith());
        AssertJUnit.assertFalse(exiled.mayPlay(p).isEmpty());
    }
    // A double-faced clone copying a prepare creature makes a prepared spell from the copied states alone,
    // so it claims no back face of the clone's own card
    @Test
    public void preparedSpellOfDoubleFacedCloneHasOnlyTheCopiedStates() {
        Game game = initAndCreateGame();
        Player p = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, p);
        Card emeritus = addCard("Emeritus of Ideation", p);
        Card mimic = addCard("Glasspool Mimic", p);

        mimic.addRemembered(emeritus);
        SpellAbility clone = AbilityFactory.getAbility("DB$ Clone | Defined$ Remembered", mimic);
        clone.setActivatingPlayer(p);
        AbilityUtils.resolve(clone);
        AssertJUnit.assertEquals("Emeritus of Ideation", mimic.getName());
        AssertJUnit.assertTrue(mimic.hasState(CardStateName.PreparedSpell));
        SpellAbility prepare = AbilityFactory.getAbility("DB$ AlterAttribute | Defined$ Self | Attributes$ Prepared", mimic);
        prepare.setActivatingPlayer(p);
        AbilityUtils.resolve(prepare);

        Card prepared = mimic.getPreparedSpell();
        AssertJUnit.assertNotNull(prepared);
        AssertJUnit.assertEquals("Ancestral Recall", prepared.getName());
        AssertJUnit.assertFalse(prepared.isTransformable());
        AssertJUnit.assertFalse(prepared.hasPlayableLandFace());

        Card lki = CardCopyService.getLKICopy(prepared);
        AssertJUnit.assertEquals(CardStateName.PreparedSpell, lki.getCurrentStateName());
        AssertJUnit.assertEquals("Ancestral Recall", lki.getName());
        AssertJUnit.assertEquals("Emeritus of Ideation", lki.getState(CardStateName.Original).getName());
        AssertJUnit.assertFalse(lki.getSpells().isEmpty());
    }

    // 707.2: a token copy of a face-down double-faced permanent copies only the face-down characteristics
    @Test
    public void tokenCopyOfFaceDownDoubleFacedCreatureIsAFaceDownTwoTwo() {
        assertTokenCopyOfFaceDownIsAFaceDownTwoTwo("Delver of Secrets");
    }

    @Test
    public void tokenCopyOfFaceDownModalDoubleFacedCreatureIsAFaceDownTwoTwo() {
        Card token = assertTokenCopyOfFaceDownIsAFaceDownTwoTwo("Kazandu Mammoth");
        AssertJUnit.assertFalse(token.hasPlayableLandFace());
    }

    private Card assertTokenCopyOfFaceDownIsAFaceDownTwoTwo(String name) {
        Game game = initAndCreateGame();
        Player p = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, p);
        Card original = addCard(name, p);
        original.turnFaceDown(true);
        AssertJUnit.assertTrue(original.isFaceDown());
        Card host = addCard("Island", p);

        host.addRemembered(original);
        SpellAbility copy = AbilityFactory.getAbility("DB$ CopyPermanent | Defined$ Remembered", host);
        copy.setActivatingPlayer(p);
        AbilityUtils.resolve(copy);

        Card token = null;
        for (Card c : p.getCardsIn(ZoneType.Battlefield)) {
            if (c.isToken()) {
                token = c;
            }
        }
        AssertJUnit.assertNotNull(token);
        AssertJUnit.assertEquals(2, token.getNetPower());
        AssertJUnit.assertEquals(2, token.getNetToughness());
        AssertJUnit.assertTrue(token.getName().isEmpty());
        Card lki = CardCopyService.getLKICopy(token);
        AssertJUnit.assertEquals(2, lki.getNetPower());
        return token;
    }
}
