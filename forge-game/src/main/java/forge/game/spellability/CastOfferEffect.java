package forge.game.spellability;

import forge.game.ability.ApiType;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Literal instructions for one optional cast cost, not an evaluation or resolution
 * preview. The caller supplies the exact uncommitted spell and its offered costs.
 */
public record CastOfferEffect(int damageWithoutCost, int damageWithCost, int scryWithCost) {
    private static final Set<String> DAMAGE_PARAMS = Set.of(
            "SP", "Cost", "ValidTgts", "TgtPrompt", "NumDmg", "SpellDescription",
            "SubAbility", "RememberDamaged", "ReplaceDyingDefined", "WithoutManaCost");
    private static final Set<String> SCRY_PARAMS = Set.of("DB", "Condition", "ScryNum", "SubAbility");
    private static final Set<String> CLEANUP_PARAMS = Set.of("DB", "ClearRemembered");
    // The effect owns these parameters. Here they form one recognized structure.
    private static final Map<String, String> EXILE_TAIL = Map.of("RememberDamaged", "True", "ReplaceDyingDefined", "Remembered");
    private static final Set<String> TARGET_CLASSES = Set.of("Any", "Creature", "Creature,Planeswalker");
    private static final Pattern CONDITIONAL_LITERAL = Pattern.compile("Count\\$(Kicked|Bargain)\\.([0-9]+)\\.([0-9]+)");

    public static CastOfferEffect inspect(SpellAbility spell, List<OptionalCostValue> offered) {
        if (offered.size() != 1 || !spell.isSpell() || spell.getApi() != ApiType.DealDamage
                || spell.getOptionalCosts().iterator().hasNext()
                || !DAMAGE_PARAMS.containsAll(spell.getMapParams().keySet())
                || (spell.hasParam("WithoutManaCost") && !"True".equals(spell.getParam("WithoutManaCost")))
                || !spell.hasParam("ValidTgts") || !TARGET_CLASSES.contains(spell.getParam("ValidTgts"))
                || !spell.hasParam("NumDmg")) {
            return null;
        }
        OptionalCost cost = offered.get(0).getType();
        if (cost != OptionalCost.Kicker1 && cost != OptionalCost.Bargain) {
            return null;
        }
        String amount = spell.getParam("NumDmg");
        String expression = amount.indexOf('$') >= 0 ? amount : spell.getSVar(amount);
        var match = CONDITIONAL_LITERAL.matcher(expression);
        if (!match.matches() || !match.group(1).equals(cost == OptionalCost.Kicker1 ? "Kicked" : "Bargain")) {
            return null;
        }
        Integer paid = literal(match.group(2));
        Integer plain = literal(match.group(3));
        if (paid == null || plain == null || paid.equals(plain)) {
            return null;
        }
        SpellAbility scry = spell.getSubAbility();
        if (cost == OptionalCost.Kicker1) {
            return scry == null && !spell.hasParam("SubAbility")
                    && Collections.disjoint(spell.getMapParams().keySet(), EXILE_TAIL.keySet())
                    ? new CastOfferEffect(plain, paid, 0) : null;
        }
        if (scry == null || scry.getApi() != ApiType.Scry
                || !"Bargain".equals(scry.getParam("Condition"))
                || !SCRY_PARAMS.containsAll(scry.getMapParams().keySet())) {
            return null;
        }
        if (!hasSupportedTail(spell, scry)) {
            return null;
        }
        Integer count = literal(scry.getParam("ScryNum"));
        return count == null || count == 0 ? null : new CastOfferEffect(plain, paid, count);
    }

    private static boolean hasSupportedTail(SpellAbility spell, SpellAbility scry) {
        SpellAbility cleanup = scry.getSubAbility();
        if (cleanup == null) {
            return !scry.hasParam("SubAbility")
                    && Collections.disjoint(spell.getMapParams().keySet(), EXILE_TAIL.keySet());
        }
        // Damage may have an unconditional exile-instead clause. The comparison only names
        // damage and scry; the shared printed instruction remains visible on both offers.
        return spell.getMapParams().entrySet().containsAll(EXILE_TAIL.entrySet())
                && cleanup.getApi() == ApiType.Cleanup && cleanup.getSubAbility() == null
                && "True".equals(cleanup.getParam("ClearRemembered"))
                && CLEANUP_PARAMS.containsAll(cleanup.getMapParams().keySet());
    }

    private static Integer literal(String text) {
        if (text == null || text.isEmpty() || !text.chars().allMatch(c -> c >= '0' && c <= '9')) {
            return null;
        }
        try {
            return Integer.valueOf(text);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
