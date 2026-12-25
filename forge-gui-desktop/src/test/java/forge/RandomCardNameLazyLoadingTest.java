package forge;

import forge.ai.AITest;
import forge.card.CardFacePredicates;
import forge.card.CardMockTestCase;
import forge.card.ICardFace;
import forge.game.Game;
import forge.game.ability.AbilityFactory;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.gamesimulationtests.util.CardDatabaseHelper;
import forge.localinstance.properties.ForgeConstants;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

/** With cards loaded on demand, a random card name must not load every card first. */
public class RandomCardNameLazyLoadingTest extends AITest {
    private StaticData eager;
    private StaticData lazy;

    @BeforeMethod
    public void useLazyCards() {
        eager = StaticData.instance();
        lazy = CardDatabaseHelper.createStaticData("RandomCardNameLazyLoadingTest", true);
        lazy.resetLazyLoadedCards();
        CardMockTestCase.setStaticDataInstance(eager);
    }

    @AfterMethod(alwaysRun = true)
    public void useEagerCards() {
        CardMockTestCase.setStaticDataInstance(eager);
    }

    @Test
    public void namesARandomCreatureWithoutLoadingEveryCard() {
        final Set<String> names = new HashSet<>();
        for (int i = 0; i < 5; i++) {
            final String name = nameRandomCard("Creature.cmcEQ3");
            final ICardFace face = lazy.getCommonCards().getFaceByName(name);
            assertTrue(face.getType().isCreature(), name);
            assertEquals(face.getManaCost().getCMC(), 3, name);
            names.add(name);
        }
        assertTrue(names.size() > 1, names.toString());
        assertFewCardsLoaded();
    }

    @Test
    public void namesARandomCardWhenFewFit() {
        final String name = nameRandomCard("Planeswalker.Liliana");
        assertTrue(lazy.getCommonCards().getFaceByName(name).getType().hasSubtype("Liliana"), name);
        assertFewCardsLoaded();
    }

    @Test
    public void namesNothingWhenNoCardFits() {
        assertEquals(nameRandomCard("Creature.cmcEQ99"), "");
        assertFewCardsLoaded();
    }

    @DataProvider
    public Object[][] filters() {
        return new Object[][] { { "Card" }, { "Creature.cmcEQ0" }, { "Artifact.cmcEQ2" }, { "Planeswalker" }, { "Card.nonLand" } };
    }

    @Test(dataProvider = "filters")
    public void everyCardThatFitsCanBeNamed(String valid) {
        final Predicate<ICardFace> filter = CardFacePredicates.valid(valid);
        final Set<String> expected = eager.getCommonCards().streamAllFaces().filter(filter)
                .map(face -> CardStorageReader.indexNameOf(face.getName())).collect(Collectors.toCollection(TreeSet::new));
        final Set<String> found = new TreeSet<>(new CardStorageReader(ForgeConstants.CARD_DATA_DIR, null, true).findFaces(filter));
        assertFalse(expected.isEmpty());
        final Set<String> missing = new TreeSet<>(expected);
        missing.removeAll(found);
        found.removeAll(expected);
        assertEquals(missing + " " + found, "[] []");
    }

    @Test
    public void namesARandomCardWithEveryCardLoaded() {
        final ICardFace face = eager.getCommonCards().getFaceByName(nameRandomCard("Creature.cmcEQ3", eager));
        assertTrue(face.getType().isCreature(), face.getName());
        assertEquals(face.getManaCost().getCMC(), 3, face.getName());
    }

    @Test
    public void cardWithFlavorNamesCountsOnce() {
        final Predicate<ICardFace> bolt = face -> face.getName().equals("Lightning Bolt");
        assertTrue(eager.getCommonCards().streamAllFaces().filter(bolt).count() > 1);
        assertEquals(eager.loadedFaceNames(bolt), List.of("Lightning Bolt"));
        assertEquals(eager.getRandomFace(bolt).getName(), "Lightning Bolt");
    }

    private String nameRandomCard(String valid) {
        return nameRandomCard(valid, lazy);
    }

    private String nameRandomCard(String valid, StaticData cards) {
        final Game game = initAndCreateGame();
        final Player player = game.getPlayers().get(0);
        final Card host = addCard("Island", player);
        final SpellAbility ability = AbilityFactory.getAbility(
                "DB$ NameCard | Defined$ You | AtRandom$ True | ValidCards$ " + valid, host);
        ability.setActivatingPlayer(player);
        CardMockTestCase.setStaticDataInstance(cards);
        ability.resolve();
        return host.getNamedCard();
    }

    private void assertFewCardsLoaded() {
        final long loaded = lazy.getCommonCards().streamAllFaces().count();
        assertTrue(loaded < 100, loaded + " faces loaded");
    }
}
