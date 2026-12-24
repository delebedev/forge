package forge.token;

import com.google.common.collect.ImmutableSet;
import com.google.common.collect.Iterables;
import com.google.common.collect.Lists;
import com.google.common.collect.Sets;

import forge.card.CardDb;
import forge.card.CardEdition;
import forge.card.CardRules;
import forge.item.IPaperCard;
import forge.item.PaperToken;
import forge.util.Aggregates;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.function.Predicate;

public class TokenDb implements ITokenDatabase {
    // Expected naming convention of scripts
    // token_name
    // minor_demon
    // marit_lage
    // gold

    // colors_power_toughness_cardtypes_sub_types_keywords
    // Some examples:
    // c_3_3_a_phyrexian_wurm_lifelink
    // w_2_2_knight_first_strike

    // The image names should be the same as the script name + _set
    // If that isn't found, consider falling back to the original token
    // Filled as tokens are looked up, by every game in the process: a key's printings are published all at once.
    // A set keeps Aggregates.random drawing once per printing; a List would change what a seed picks.
    private final Map<String, ImmutableSet<PaperToken>> allTokenByName = new ConcurrentHashMap<>();
    private final Map<String, PaperToken> extraTokensByName = new ConcurrentSkipListMap<>(String.CASE_INSENSITIVE_ORDER);

    private final CardEdition.Collection editions;
    private final Map<String, CardRules> rulesByName;
    // edition codes already reported as missing, so each is logged once
    private final Set<String> missingEditions = Sets.newConcurrentHashSet();

    // null preserves first-alphabetical match; adventure pushes a filter here.
    private Predicate<CardEdition> defaultEditionFilter = null;
    // Blocklist of "{EDITION_CODE}/{tokenScript}" pairs; skipped in fallback.
    private Set<String> restrictedTokenEntries = Collections.emptySet();
    // When true and a host-card date is known, pick the legal edition whose
    // release date is closest to the host's, so eras match (e.g. a 1999 card
    // gets a 1998 Unglued token rather than a 2002 Player Rewards print).
    private boolean preferEraMatchedArt = false;

    public TokenDb(Map<String, CardRules> rules, CardEdition.Collection editions) {
        this.rulesByName = rules;
        this.editions = editions;
    }

    public void setDefaultEditionFilter(Predicate<CardEdition> filter) {
        this.defaultEditionFilter = filter;
    }

    public void setRestrictedTokenEntries(Set<String> entries) {
        this.restrictedTokenEntries = entries != null ? entries : Collections.emptySet();
    }

    public void setPreferEraMatchedArt(boolean flag) {
        this.preferEraMatchedArt = flag;
    }

    /**
     * The rules of a token script, without picking a printing. {@link #getToken} picks a printing at random from
     * the current thread's {@link forge.util.MyRandom} stream, so a caller that only needs the rules, and above
     * all one that caches them across games, must ask here: otherwise filling its cache draws from whichever
     * game is running, and later games depend on which games came before them.
     */
    public CardRules getTokenRules(String tokenName) {
        CardRules rules = rulesByName.get(tokenName);
        if (rules == null && ("w_2_2_spirit".equals(tokenName) || "w_3_3_spirit".equals(tokenName))) { // Hotfix for Endure Token
            rules = rulesByName.get("w_x_x_spirit");
        }
        return rules;
    }

    public boolean containsRule(String rule) {
        return this.rulesByName.containsKey(rule);
    }

    public void preloadTokens() {
        for (CardEdition edition : this.editions) {
            for (String name : edition.getTokens().keySet()) {
                loadTokenFromSet(edition, name);
            }
        }
    }

    protected boolean loadTokenFromSet(CardEdition edition, String name) {
        String fullName = String.format("%s_%s", name, edition.getCode().toLowerCase());
        if (allTokenByName.containsKey(fullName)) {
            return true;
        }
        if (!edition.getTokens().containsKey(name)) {
            return false;
        }

        ImmutableSet.Builder<PaperToken> printings = ImmutableSet.builder();
        for (CardEdition.EditionEntry t : edition.getTokens().get(name)) {
            printings.add(addTokenInSet(edition, name, t));
        }
        allTokenByName.putIfAbsent(fullName, printings.build());
        return true;
    }

    protected PaperToken addTokenInSet(CardEdition edition, String name, CardEdition.EditionEntry t) {
        CardRules rules = getTokenRules(name);
        if (rules == null) {
            throw new RuntimeException("wrong token name:" + name);
        }
        return new PaperToken(rules, edition, name, t.collectorNumber(), t.artistName());
    }

    // Null filter: historical first-alphabetical match. Non-null: random among
    // editions that register the token and pass the filter, or null if none.
    // When preferEraMatchedArt is on and hostDate != null, instead picks the
    // legal edition whose release date is closest to hostDate.
    public PaperToken getTokenFromEditions(String tokenName, Predicate<CardEdition> editionFilter, Date hostDate) {
        if (editionFilter == null) {
            for (CardEdition edition : this.editions) {
                if (restrictedTokenEntries.contains(edition.getCode() + "/" + tokenName)) continue;
                String fullName = String.format("%s_%s", tokenName, edition.getCode().toLowerCase());
                if (loadTokenFromSet(edition, tokenName)) {
                    return Aggregates.random(allTokenByName.get(fullName));
                }
            }
            return null;
        }
        List<CardEdition> legal = new ArrayList<>();
        for (CardEdition edition : this.editions) {
            if (!loadTokenFromSet(edition, tokenName)) continue;
            if (restrictedTokenEntries.contains(edition.getCode() + "/" + tokenName)) continue;
            if (editionFilter.test(edition)) legal.add(edition);
        }
        if (legal.isEmpty()) return null;
        CardEdition pick;
        if (preferEraMatchedArt && hostDate != null) {
            pick = legal.get(0);
            long best = Math.abs(pick.getDate().getTime() - hostDate.getTime());
            for (int i = 1; i < legal.size(); i++) {
                long delta = Math.abs(legal.get(i).getDate().getTime() - hostDate.getTime());
                if (delta < best) {
                    best = delta;
                    pick = legal.get(i);
                }
            }
        } else {
            pick = Aggregates.random(legal);
        }
        String fullName = String.format("%s_%s", tokenName, pick.getCode().toLowerCase());
        return Aggregates.random(allTokenByName.get(fullName));
    }

    protected PaperToken fallbackToken(String name, String hostEditionCode) {
        Date hostDate = null;
        if (hostEditionCode != null) {
            CardEdition host = this.editions.get(hostEditionCode);
            if (host != null) hostDate = host.getDate();
        }
        return getTokenFromEditions(name, defaultEditionFilter, hostDate);
    }

    @Override
    public PaperToken getToken(String tokenName) {
        return getToken(tokenName, CardEdition.UNKNOWN.getCode());
    }

    @Override
    public PaperToken getToken(String tokenName, String edition) {
        return getToken(tokenName, edition, -1);
    }

    @Override
    public PaperToken getToken(String tokenName, String edition, int artIndex) {
        // An edition this machine lacks has no tokens of its own: the fallback below picks one.
        CardEdition realEdition = editions.get(edition);
        if (realEdition == null) {
            if (edition != null && !edition.isEmpty() && !CardEdition.UNKNOWN_CODE.equals(edition) && missingEditions.add(edition)) {
                System.err.println("TokenDb: no edition with code '" + edition + "', using a fallback printing for its tokens");
            }
            realEdition = CardEdition.UNKNOWN;
        }
        String fullName = String.format("%s_%s", tokenName, realEdition.getCode().toLowerCase());

        // Token exists in edition, return token at artIndex or a random one.
        if (loadTokenFromSet(realEdition, tokenName)) {
            Collection<PaperToken> collection = allTokenByName.get(fullName);

            if (artIndex < 1 || artIndex > collection.size()) {
                return Aggregates.random(collection);
            }

            return Iterables.get(collection, artIndex - 1);
        }
        PaperToken fallback = this.fallbackToken(tokenName, edition);
        if (fallback != null) {
            return fallback;
        }

        CardRules cr = rulesByName.get(tokenName);
        if (!extraTokensByName.containsKey(fullName) && cr != null) {
            try {
                PaperToken pt = new PaperToken(cr, realEdition, tokenName, "", IPaperCard.NO_ARTIST_NAME);
                PaperToken earlier = extraTokensByName.putIfAbsent(fullName, pt);
                return earlier != null ? earlier : pt;
            } catch(Exception e) {
                throw e;
            }
        }

        return extraTokensByName.get(fullName);
    }

    @Override
    public PaperToken getTokenFromEditions(String tokenName, CardDb.CardArtPreference fromSet) {
        return null;
    }

    @Override
    public PaperToken getTokenFromEditions(String tokenName, Date printedBefore, CardDb.CardArtPreference fromSet) {
        return null;
    }

    @Override
    public PaperToken getTokenFromEditions(String tokenName, Date printedBefore, CardDb.CardArtPreference fromSet, int artIndex) {
        return null;
    }

    @Override
    public PaperToken getFoiled(PaperToken cpi) {
        return null;
    }

    @Override
    public int getPrintCount(String cardName, String edition) {
        return 0;
    }

    @Override
    public int getMaxPrintCount(String cardName) {
        return 0;
    }

    @Override
    public int getArtCount(String cardName, String edition) {
        return 0;
    }

    @Override
    public Collection<PaperToken> getUniqueTokens() {
        return null;
    }

    @Override
    public List<PaperToken> getAllTokens() {
        return Lists.newArrayList(iterator());
    }

    @Override
    public List<PaperToken> getAllTokens(String tokenName) {
        return null;
    }

    @Override
    public List<PaperToken> getAllTokens(Predicate<PaperToken> predicate) {
        return null;
    }

    @Override
    public Predicate<? super PaperToken> wasPrintedInSets(List<String> allowedSetCodes) {
        return null;
    }

    @Override
    public Iterator<PaperToken> iterator() {
        return Iterables.concat(allTokenByName.values()).iterator();
    }

    public Map<String, CardRules> getRules() { return this.rulesByName;}
}
