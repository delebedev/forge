package forge.deck;

import forge.CardStorageReader;
import forge.ImageKeys;
import forge.StaticData;
import forge.util.Localizer;
import forge.deck.DeckRecognizer.Token;
import forge.deck.DeckRecognizer.TokenType;
import org.testng.annotations.Test;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertSame;

public class DeckRecognizerLazyLoadingTest {
    @Test
    public void importsExactPrintingBeforeCardIsLoaded() throws IOException {
        // StaticData's constructor makes the lazy fixture the JVM-wide instance; later tests must get theirs back
        final StaticData previous = StaticData.instance();
        try {
            importExactPrinting();
        } finally {
            setStaticDataInstance(previous);
        }
    }

    @Test
    public void leavesTheSharedDatabaseAsItFound() throws IOException {
        final StaticData previous = StaticData.instance();
        importsExactPrintingBeforeCardIsLoaded();
        assertSame(StaticData.instance(), previous);
    }

    private static void setStaticDataInstance(final StaticData data) {
        try {
            final Field instance = StaticData.class.getDeclaredField("lastInstance");
            instance.setAccessible(true);
            instance.set(null, data);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private void importExactPrinting() throws IOException {
        final Path resources = Path.of("../forge-gui/res").toAbsolutePath().normalize();
        // StaticData reads token scripts through the localizer while it is constructed
        Localizer.getInstance().initialize(
                "en-US",
                Path.of("..", "forge-gui", "res", "languages").toAbsolutePath().toString());
        // the card and token directories stay distinct so no later lookup takes the token fallback
        ImageKeys.initializeDirs(
                resources.resolve("cardsfolder").toString(),
                Collections.emptyMap(),
                resources.resolve("tokenscripts").toString(),
                "",
                "",
                "",
                "",
                "",
                "");
        CardStorageReader reader = new CardStorageReader(resources.resolve("cardsfolder").toString(), null, true);
        CardStorageReader tokenReader = new CardStorageReader(resources.resolve("tokenscripts").toString(), null, false);
        Path customEditions = Files.createTempDirectory("forge-empty-editions");
        StaticData data;
        try {
            data = new StaticData(reader, tokenReader, null, null, resources.resolve("editions").toString(),
                    customEditions.toString(), resources.resolve("blockdata").toString(), "",
                    "Latest Art All Editions", true, false, false);
        } finally {
            Files.delete(customEditions);
        }
        assertFalse(data.getCommonCards().getAllCards().stream()
                .anyMatch(card -> card.getName().equals("Hearthborn Battler")));

        Token token = new DeckRecognizer().recogniseCardToken("4 Hearthborn Battler (BLB) 139", null);

        assertEquals(token.getType(), TokenType.LEGAL_CARD);
        assertEquals(token.getQuantity(), 4);
        assertEquals(token.getCard().getName(), "Hearthborn Battler");
        assertEquals(token.getCard().getEdition(), "BLB");
        assertEquals(token.getCard().getCollectorNumber(), "139");
        assertNotNull(StaticData.instance().getAllTokens().getToken("w_1_1_warrior", "ZZQ"));
    }
}
