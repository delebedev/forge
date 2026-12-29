package forge.game;

import java.util.Set;

import forge.game.card.Card;
import forge.game.keyword.Keyword;
import forge.game.staticability.StaticAbility;
import forge.game.staticability.StaticAbilityLayer;
import forge.game.staticability.StaticAbilityMode;
import forge.game.staticability.StaticAbilitySources;
import forge.game.zone.Zone;
import forge.game.zone.ZoneType;

/**
 * Cheap questions that tell whether {@link GameActionUtil#getAlternativeCosts} needs a full static ability check on a
 * copy of the card it asks about.
 */
public final class CastLookahead {
    // What a continuous effect can have besides the keywords it grants, without doing anything else to the cards.
    private static final Set<String> KEYWORD_GRANT_PARAMS = Set.of("Mode", "Affected", "AffectedZone", "EffectZone",
            "Condition", "CheckSVar", "SVarCompare", "AddKeyword", "Description", "Secondary");
    // Keywords that only matter once the spell is cast: they add no way to cast it and do not change its cost.
    private static final Set<Keyword> KEYWORDS_AFTER_CASTING = Set.of(Keyword.CASCADE, Keyword.DEMONSTRATE,
            Keyword.REBOUND, Keyword.RIPPLE, Keyword.SPLIT_SECOND, Keyword.STORM);

    private CastLookahead() { }

    /**
     * Whether a look at a copy of a card as if it were on the stack is needed to know how it can be cast and what it
     * costs. That takes an effect that gives spells an ability. If those only grant keywords such as cascade or ripple,
     * and nothing else changes spells, the look is not needed.
     */
    public static boolean canStaticsChangeHowToCast(final Game game) {
        return game.getAction().hasStaticAbilityAffectingZone(ZoneType.Stack, StaticAbilityLayer.ABILITIES)
                && doesMoreToSpellsThanGrantKeywordsAfterCasting(game);
    }

    /**
     * Whether static abilities can treat {@code lki}, a copy with other characteristics (another face, face down,
     * bestowed), differently from {@code real}, the card it stands in for. An effect on the card itself also counts: the
     * copy took it over, and it may not apply to the copy.
     */
    public static boolean canStaticsTellApart(final Game game, final Card lki, final Card real) {
        final Zone zone = game.getZoneOf(real);
        return zone == null || game.getAction().canStaticLookaheadChangeAnything(zone.getZoneType(), lki, real)
                || game.getAction().hasStaticAbilityAffectingCard(zone.getZoneType(), real);
    }

    private static boolean doesMoreToSpellsThanGrantKeywordsAfterCasting(final Game game) {
        for (final Card ca : StaticAbilitySources.cardsWithMode(game, StaticAbilityMode.Continuous)) {
            for (final StaticAbility stAb : ca.getStaticAbilities()) {
                if (stAb.checkConditions(StaticAbilityMode.Continuous)
                        && ZoneType.listValueOf(stAb.getParamOrDefault("AffectedZone", ZoneType.Battlefield.toString())).contains(ZoneType.Stack)
                        && !grantsOnlyKeywordsAfterCasting(stAb)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean grantsOnlyKeywordsAfterCasting(final StaticAbility stAb) {
        if (!stAb.hasParam("AddKeyword") || !KEYWORD_GRANT_PARAMS.containsAll(stAb.getMapParams().keySet())) {
            return false;
        }
        for (final String keyword : stAb.getParam("AddKeyword").split(" & ")) {
            if (!KEYWORDS_AFTER_CASTING.contains(Keyword.getInstance(keyword).getKeyword())) {
                return false;
            }
        }
        return true;
    }
}
