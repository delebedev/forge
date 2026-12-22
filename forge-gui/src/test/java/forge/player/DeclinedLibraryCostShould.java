package forge.player;

import forge.game.GameEntity;
import forge.game.card.Card;
import forge.game.card.CardCollectionView;
import forge.game.cost.Cost;
import forge.game.cost.CostPart;
import forge.game.player.DelayedReveal;
import forge.game.player.PlaySpellAbility;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import forge.util.collect.FCollectionView;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

public class DeclinedLibraryCostShould {
    @DataProvider
    public Object[][] answers() {
        return new Object[][] { { false }, { true } };
    }

    /** Jötun Grunt's cumulative upkeep: put cards from a single graveyard on the bottom of a library. */
    @Test(dataProvider = "answers")
    public void decliningTheSingleGraveyardCostLeavesItUnpaid(final boolean pays) {
        HumanControlledGame g = new HumanControlledGame();
        Card grunt = g.card(g.human, "Grunt", "Types:Creature Giant", "PT:4/4");
        g.human.getZone(ZoneType.Battlefield).add(grunt);
        g.human.getZone(ZoneType.Graveyard).add(g.card(g.human, "First", "Types:Creature Bear", "PT:2/2"));
        g.human.getZone(ZoneType.Graveyard).add(g.card(g.human, "Second", "Types:Creature Bear", "PT:2/2"));
        PlayerControllerHuman controller = new PlayerControllerHuman(g.game, g.human, g.human.getLobbyPlayer()) {
            @Override
            public CardCollectionView chooseCardsForCost(CardCollectionView offered, SpellAbility ability,
                    CostPart part, int amount, boolean optional, String prompt) {
                return pays ? offered : null;
            }

            @Override
            public <T extends GameEntity> T chooseSingleEntityForEffect(FCollectionView<T> options, DelayedReveal reveal,
                    SpellAbility ability, String title, boolean optional, Player related, Map<String, Object> params) {
                return options.getFirst();
            }

            @Override
            public CardCollectionView orderMoveToZoneList(CardCollectionView cards, ZoneType destination, SpellAbility source) {
                return cards;
            }
        };
        controller.setGui(g.gui.asGui());
        g.human.dangerouslySetController(controller);
        SpellAbility upkeep = new SpellAbility.EmptySa(grunt, g.human);

        boolean paid = PlaySpellAbility.payCostDuringAbilityResolve(controller, g.human,
                new Cost("PutCardToLibFromSameGrave<2/-1/Card>", true), upkeep, null);

        assertThat(paid).isEqualTo(pays);
        assertThat(g.human.getCardsIn(ZoneType.Graveyard)).hasSize(pays ? 0 : 2);
        assertThat(g.human.getCardsIn(ZoneType.Library)).hasSize(pays ? 2 : 0);
    }
}
