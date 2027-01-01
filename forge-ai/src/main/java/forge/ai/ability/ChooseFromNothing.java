package forge.ai.ability;

import forge.ai.ComputerUtilCard;
import forge.game.ability.AbilityUtils;
import forge.game.card.Card;
import forge.game.card.CardCollectionView;
import forge.game.card.CardLists;
import forge.game.cost.Cost;
import forge.game.cost.CostDiscard;
import forge.game.cost.CostExile;
import forge.game.cost.CostReturn;
import forge.game.cost.CostSacrifice;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

import java.util.List;

/** Tells {@link ChooseCardAi} and the simulation AI when a {@code ChooseCard} has nothing, or nothing new, to choose. */
public final class ChooseFromNothing {
    private ChooseFromNothing() { }

    /**
     * Whether a {@code ChooseCard} could choose no card, read as {@code ChooseCardEffect} reads its choices: what
     * follows acts on the chosen cards, so the ability does nothing (Akiri, Fearless Voyager with no equipped
     * creature). A card the cost moves out of the choice zone is no choice. Choices that depend on resolution are
     * not read.
     */
    public static boolean choosesFromNothing(final Player ai, final SpellAbility sa) {
        final CardCollectionView choices = choices(ai, sa);
        return choices != null && choices.isEmpty();
    }

    /**
     * Whether an ability that does nothing but choose a card would choose the one it has already chosen (Koh, the Face
     * Stealer). An ability that goes on to act on the choice may well repeat it.
     */
    public static boolean repeatsItsChoice(final Player ai, final SpellAbility sa) {
        final Card host = sa.getHostCard();
        if (sa.getRootAbility() != sa || sa.getSubAbility() != null || sa.hasParam("AILogic") || !host.hasChosenCard()
                || !"1".equals(sa.getParamOrDefault("Amount", "1"))) {
            return false;
        }
        final CardCollectionView choices = choices(ai, sa);
        if (choices == null || choices.isEmpty()) {
            return false;
        }
        // the card ChooseCardAi picks without an AILogic
        return host.hasChosenCard("Koh, the Face Stealer".equals(host.getName())
                ? ChooseCardAi.kohsChoice(choices) : ComputerUtilCard.getBestAI(choices));
    }

    /** The cards to choose from, or null when they can't be read before the ability resolves. */
    private static CardCollectionView choices(final Player ai, final SpellAbility sa) {
        if (sa.hasParam("AllCards") || sa.hasParam("IncludeSpellsOnStack")
                || sa.hasParam("Choices") && readsRuntime(sa.getParam("Choices"))) {
            return null;
        }
        final Card host = sa.getHostCard();
        CardCollectionView choices;
        if (sa.hasParam("DefinedCards")) {
            choices = AbilityUtils.getDefinedCards(host, sa.getParam("DefinedCards"), sa);
        } else {
            final List<ZoneType> zones = sa.hasParam("ChoiceZone") ? ZoneType.listValueOf(sa.getParam("ChoiceZone"))
                    : List.of(ZoneType.Battlefield);
            choices = ai.getGame().getCardsIn(zones);
            if (sa.hasParam("Choices")) {
                choices = CardLists.getValidCards(choices, sa.getParam("Choices"), ai, host, sa);
            }
        }
        if ("Chooser".equals(sa.getParam("ControlledByPlayer"))) {
            final List<Player> choosers = AbilityUtils.getDefinedPlayers(host, sa.getParamOrDefault("Defined", "You"), sa);
            choices = CardLists.filter(choices, c -> choosers.contains(c.getController()));
        }
        if (costMovesHost(sa)) {
            choices = CardLists.filter(choices, c -> !c.equals(host));
        }
        return choices;
    }

    /** A cost that exiles, discards, sacrifices or returns the ability's own host (Holographic Double from hand). */
    private static boolean costMovesHost(final SpellAbility sa) {
        final Cost cost = sa.getPayCosts();
        return cost != null && cost.getCostParts().stream().anyMatch(part -> part.payCostFromSource()
                && (part instanceof CostExile || part instanceof CostDiscard || part instanceof CostSacrifice
                        || part instanceof CostReturn));
    }

    /** A valid-cards string that depends on something decided while the ability resolves: not read. */
    private static boolean readsRuntime(final String valid) {
        return valid.contains("Targeted") || valid.contains("Remembered") || valid.contains("Imprinted")
                || valid.contains("Chosen") || valid.contains("ParentTarget") || valid.contains("TriggeredCard");
    }
}
