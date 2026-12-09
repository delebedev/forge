package forge.card;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;

import java.security.SecureRandom;
import java.util.Random;
import java.util.function.Predicate;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.Test;

import forge.StaticData;
import forge.item.PaperCard;
import forge.token.TokenDb;
import forge.util.MyRandom;

/**
 * Looking up a token's rules must not draw from the current thread's random stream. The token
 * database is shared by every game in the process, while each game seeds its own stream: a rules
 * lookup that picks a printing at random makes a seeded game depend on which token lookups the
 * games before it already made (and cached).
 */
public class TokenRulesLookupTest extends CardMockTestCase {

    @AfterMethod(alwaysRun = true)
    public void restoreUnseeded() {
        MyRandom.setRandom(new SecureRandom());
    }

    @Test
    public void testDeckHintsTokenRulesDrawNothing() {
        Predicate<CardRules> hints = DeckHints.rulesWithTokens(rules -> false);
        MyRandom.setRandom(new Random(1));
        long before = MyRandom.callCount();
        int cardsWithTokens = 0;
        for (PaperCard card : StaticData.instance().getCommonCards().getUniqueCards()) {
            if (!card.getRules().getTokens().isEmpty()) {
                cardsWithTokens++;
                hints.test(card.getRules());
            }
        }
        assertTrue(cardsWithTokens > 0, "the database holds cards that make tokens");
        assertEquals(MyRandom.callCount(), before, "deck hints drew from the game's random stream");
    }

    @Test
    public void testGetTokenRulesDrawsNothingAndMatchesGetToken() {
        TokenDb tokens = StaticData.instance().getAllTokens();
        MyRandom.setRandom(new Random(1));
        long before = MyRandom.callCount();
        CardRules rules = tokens.getTokenRules("w_1_1_soldier");
        CardRules spirit = tokens.getTokenRules("w_2_2_spirit");
        assertEquals(MyRandom.callCount(), before, "a rules lookup drew from the game's random stream");

        assertNotNull(rules);
        assertEquals(rules, tokens.getToken("w_1_1_soldier").getRules());
        assertNotNull(spirit, "the Endure spirit tokens fall back to w_x_x_spirit");
    }
}
