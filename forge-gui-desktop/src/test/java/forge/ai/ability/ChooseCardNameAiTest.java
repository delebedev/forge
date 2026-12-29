package forge.ai.ability;

import forge.StaticData;
import forge.ai.AITest;
import forge.card.ICardFace;
import forge.game.Game;
import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.player.PlaySpellAbility;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import org.testng.annotations.Test;

import static org.testng.AssertJUnit.assertEquals;
import static org.testng.AssertJUnit.assertNotNull;
import static org.testng.AssertJUnit.assertTrue;

public class ChooseCardNameAiTest extends AITest {
    @Test
    public void psychicPaperNamesACreatureEvenWithoutAnOpposingCreature() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(1);
        addCardToZone("Blasphemous Act", game.getPlayers().get(0), ZoneType.Graveyard);
        addCards("Plains", 2, ai);
        final Card creature = addCard("Savannah Lions", ai);
        final Card paper = addCard("Psychic Paper", ai);
        final SpellAbility equip = paper.getSpellAbilities().stream()
                .filter(sa -> sa.getApi() == ApiType.Attach).findFirst().orElseThrow();

        playAndResolve(ai, equip);

        assertEquals(creature, paper.getEquipping());
        final ICardFace face = namedFace(paper);
        assertTrue("Expected a creature name, got " + face.getName(), face.getType().isCreature());
    }

    @Test
    public void councilNamesNeitherACreatureNorALand() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(1);
        final Player opponent = game.getPlayers().get(0);
        addCard("Grizzly Bears", opponent);
        addCard("Forest", opponent);
        addCards("Plains", 2, ai);
        addCards("Island", 2, ai);

        final ICardFace face = namedFace(castPermanent(ai, "Council of the Absolute"));

        assertTrue("Expected a noncreature, nonland name, got " + face.getName(),
                !face.getType().isCreature() && !face.getType().isLand());
    }

    @Test
    public void alpineMoonNamesTheOpposingNonbasicLand() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(1);
        final Player opponent = game.getPlayers().get(0);
        addCardToZone("Steam Vents", opponent, ZoneType.Library);
        addCardToZone("Forest", opponent, ZoneType.Graveyard);
        opponent.getRegisteredPlayer().getDeck().addKeyCard("Steam Vents");
        opponent.getRegisteredPlayer().getDeck().addKeyCard("Forest");
        addCard("Stomping Ground", opponent);
        addCardToZone("Blasphemous Act", opponent, ZoneType.Graveyard);
        addCard("Mountain", ai);

        assertEquals("Stomping Ground", castPermanent(ai, "Alpine Moon").getNamedCard());
    }

    @Test
    public void meddlingMagesChooseDifferentNamesOfTheSameSplitCard() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(1);
        final Player opponent = game.getPlayers().get(0);
        final Card split = addCardToZone("Fire // Ice", opponent, ZoneType.Library);
        addCardToZone("Disenchant", opponent, ZoneType.Graveyard);
        opponent.getRegisteredPlayer().getDeck().addKeyCard(split.getName());
        addCards("Plains", 2, ai);
        addCards("Island", 2, ai);

        final String first = castPermanent(ai, "Meddling Mage").getNamedCard();
        final String second = castPermanent(ai, "Meddling Mage").getNamedCard();

        assertTrue("Expected one split face, got " + first, first.equals("Fire") || first.equals("Ice"));
        assertEquals(first.equals("Fire") ? "Ice" : "Fire", second);
    }

    private Card castPermanent(final Player player, final String name) {
        final Card card = addCardToZone(name, player, ZoneType.Hand);
        playAndResolve(player, card.getFirstSpellAbility());
        final Card permanent = player.getGame().getCardState(card);
        assertTrue(name + " should have entered the battlefield", permanent.isInPlay());
        return permanent;
    }

    private void playAndResolve(final Player player, final SpellAbility ability) {
        ability.setActivatingPlayer(player);
        assertTrue("Ability should be legal: " + ability, ability.canPlay());
        assertTrue("Ability should be paid for and played: " + ability,
                PlaySpellAbility.playSpellAbility(player.getController(), player, ability));
        assertTrue("Ability should be on the stack: " + ability, !player.getGame().getStack().isEmpty());
        player.getGame().getStack().resolveStack();
    }

    private ICardFace namedFace(final Card source) {
        final ICardFace face = StaticData.instance().getCommonCards().getFaceByName(source.getNamedCard());
        assertNotNull(source.getName() + " should name a card", face);
        return face;
    }
}
