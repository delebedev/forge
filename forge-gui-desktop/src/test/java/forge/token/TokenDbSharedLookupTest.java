package forge.token;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.Test;

import forge.StaticData;
import forge.card.CardEdition;
import forge.card.CardMockTestCase;
import forge.card.CardRules;
import forge.item.PaperToken;
import forge.util.Aggregates;
import forge.util.MyRandom;

/**
 * The token database is filled as tokens are looked up, and every game in the process shares it. A game that looks up
 * a token while another game is loading it must see all of its printings.
 */
public class TokenDbSharedLookupTest extends CardMockTestCase {

    @AfterMethod(alwaysRun = true)
    public void restoreUnseeded() {
        MyRandom.setRandom(new SecureRandom());
    }

    /** An edition and a token script it prints several times. */
    private record Reprinted(CardEdition edition, String script, List<CardEdition.EditionEntry> printings) {
        String lastNumber() { return printings.get(printings.size() - 1).collectorNumber(); }
    }

    private static List<Reprinted> reprinted() {
        TokenDb tokens = StaticData.instance().getAllTokens();
        List<Reprinted> found = new ArrayList<>();
        for (CardEdition edition : StaticData.instance().getEditions()) {
            for (String script : edition.getTokens().keySet()) {
                List<CardEdition.EditionEntry> printings = new ArrayList<>(edition.getTokens().get(script));
                if (printings.size() > 2 && tokens.getTokenRules(script) != null) {
                    found.add(new Reprinted(edition, script, printings));
                }
            }
        }
        return found;
    }

    @Test
    public void testLookupDuringAnotherLoadSeesEveryPrinting() {
        Reprinted token = reprinted().get(0);
        int count = token.printings().size();
        List<PaperToken> seenByOtherGame = new ArrayList<>();
        TokenDb db = new TokenDb(StaticData.instance().getAllTokens().getRules(), StaticData.instance().getEditions()) {
            private int added;

            @Override
            protected PaperToken addTokenInSet(CardEdition edition, String name, CardEdition.EditionEntry t) {
                if (++added == 2) {
                    // One printing is in: another game asks for the last one now, and must not have to wait for this load.
                    seenByOtherGame.add(CompletableFuture
                            .supplyAsync(() -> getToken(name, edition.getCode(), count))
                            .orTimeout(30, TimeUnit.SECONDS).join());
                }
                return super.addTokenInSet(edition, name, t);
            }
        };

        PaperToken mine = db.getToken(token.script(), token.edition().getCode(), count);

        assertEquals(seenByOtherGame.size(), 1);
        assertEquals(seenByOtherGame.get(0).getCollectorNumber(), token.lastNumber());
        assertSame(mine, seenByOtherGame.get(0), "both games use the printing that was stored first");
    }

    @Test
    public void testATokenCanBeLoadedWhileAnotherReaderWalksTheDatabase() {
        TokenDb db = new TokenDb(StaticData.instance().getAllTokens().getRules(), StaticData.instance().getEditions());
        List<Reprinted> tokens = reprinted();
        db.getToken(tokens.get(0).script(), tokens.get(0).edition().getCode(), 1);
        db.getToken(tokens.get(1).script(), tokens.get(1).edition().getCode(), 1);
        List<PaperToken> stored = db.getAllTokens();

        Iterator<PaperToken> reader = db.iterator();
        List<PaperToken> read = new ArrayList<>(List.of(reader.next()));
        db.getToken(tokens.get(2).script(), tokens.get(2).edition().getCode(), 1);
        reader.forEachRemaining(read::add);

        assertTrue(read.containsAll(stored));
    }

    @Test
    public void testASeedPicksThePrintingItAlwaysPicked() {
        Map<String, CardRules> rules = StaticData.instance().getAllTokens().getRules();
        TokenDb db = new TokenDb(rules, StaticData.instance().getEditions());
        for (Reprinted token : reprinted()) {
            // Not a List: Aggregates.random draws once for a List and once per element for anything else.
            Set<Integer> positions = new LinkedHashSet<>();
            for (int i = 0; i < token.printings().size(); i++) {
                positions.add(i);
            }
            for (int seed = 0; seed < 20; seed++) {
                MyRandom.setRandom(new Random(seed));
                String expected = token.printings().get(Aggregates.random(positions)).collectorNumber();
                long draws = MyRandom.callCount();
                MyRandom.setRandom(new Random(seed));
                assertEquals(db.getToken(token.script(), token.edition().getCode()).getCollectorNumber(), expected);
                assertEquals(MyRandom.callCount(), draws);
            }
        }
    }
}
