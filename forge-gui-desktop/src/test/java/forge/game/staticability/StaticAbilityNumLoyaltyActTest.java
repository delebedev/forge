package forge.game.staticability;

import static org.testng.AssertJUnit.assertEquals;

import org.testng.annotations.Test;

import forge.ai.AITest;
import forge.game.ability.AbilityFactory;
import forge.game.ability.AbilityUtils;
import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;

public class StaticAbilityNumLoyaltyActTest extends AITest {

    @Test
    public void chainVeilAddsAnActivationWhenOathAppliesToTheSecond() {
        final Player player = initAndCreateGame().getPhaseHandler().getPlayerTurn();
        final Card chandra = addCard("Chandra, Torch of Defiance", player);
        final SpellAbility loyalty = ability(chandra, ApiType.Dig);

        assertAllowance(loyalty, 1);
        addCard("Oath of Teferi", player);
        assertAllowance(loyalty, 2);
        final SpellAbility veil = ability(addCard("The Chain Veil", player), ApiType.Effect);
        assertEquals(0, StaticAbilityNumLoyaltyAct.remainingActivations(veil.getHostCard(), veil));
        AbilityUtils.resolve(veil);

        assertAllowance(loyalty, 3);
        chandra.addAbilityActivated(loyalty);
        assertAllowance(loyalty, 2);
        chandra.addAbilityActivated(loyalty);
        assertAllowance(loyalty, 1);
        chandra.addAbilityActivated(loyalty);
        assertAllowance(loyalty, 0);
    }

    @Test
    public void oathArrivingAfterTheSecondActivationDoesNotRestoreIt() {
        final Player player = initAndCreateGame().getPhaseHandler().getPlayerTurn();
        final Card chandra = addCard("Chandra, Torch of Defiance", player);
        final SpellAbility loyalty = ability(chandra, ApiType.Dig);
        chandra.addAbilityActivated(loyalty);
        assertAllowance(loyalty, 0);

        final SpellAbility veil = ability(addCard("The Chain Veil", player), ApiType.Effect);
        AbilityUtils.resolve(veil);
        assertAllowance(loyalty, 1);
        chandra.addAbilityActivated(loyalty);
        addCard("Oath of Teferi", player);
        assertAllowance(loyalty, 0);
        AbilityUtils.resolve(veil);
        assertAllowance(loyalty, 1);
        chandra.addAbilityActivated(loyalty);
        assertAllowance(loyalty, 0);
    }

    @Test
    public void cometGrantsActivationsOnlyToTheAbilityThatRolledSix() {
        final Player player = initAndCreateGame().getPhaseHandler().getPlayerTurn();
        final Card comet = addCard("Comet, Stellar Pup", player);
        final SpellAbility roll = ability(comet, ApiType.RollDice);
        final SpellAbility other = AbilityFactory.getAbility(
                "AB$ Mana | Cost$ AddCounter<0/LOYALTY> | Planeswalker$ True | Produced$ R", comet);
        other.setActivatingPlayer(player);
        comet.addSpellAbility(other);
        comet.addAbilityActivated(roll);

        final SpellAbility resolvingRoll = roll.copy(player);
        resolvingRoll.setOriginalAbility(roll);
        AbilityUtils.resolve(resolvingRoll.getAdditionalAbility("6"));

        assertAllowance(roll, 2);
        assertAllowance(other, 0);
    }

    private static SpellAbility ability(final Card card, final ApiType api) {
        final SpellAbility ability = card.getSpellAbilities().stream()
                .filter(sa -> sa.getApi() == api).findFirst().orElseThrow();
        ability.setActivatingPlayer(card.getController());
        return ability;
    }

    private static void assertAllowance(final SpellAbility ability, final int expected) {
        final Card card = ability.getHostCard();
        assertEquals(expected, StaticAbilityNumLoyaltyAct.remainingActivations(card, ability));
        assertEquals(expected > 0, ability.getRestrictions().canPlay(card, ability));
    }
}
