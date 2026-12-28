package forge.game.spellability;

import forge.ai.AITest;
import forge.game.Game;
import forge.game.GameActionUtil;
import forge.game.player.Player;
import forge.game.zone.ZoneType;
import forge.util.MyRandom;
import org.testng.annotations.Test;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNull;

public class CastOfferEffectTest extends AITest {
    @Test
    public void comparesTwoExactKickerOffersAndOneBargainOfferWithoutChangingThem() {
        Game game = initAndCreateGame();
        Player player = game.getPlayers().get(1);
        addCard("Ornithopter", player);
        readOffer(player, "Burst Lightning", new CastOfferEffect(2, 4, 0));
        readOffer(player, "Shivan Fire", new CastOfferEffect(2, 4, 0));
        readOffer(player, "Roil Eruption", new CastOfferEffect(3, 5, 0));
        readOffer(player, "Torch the Tower", new CastOfferEffect(2, 3, 1));
    }

    @Test
    public void refusesOtherShapesAndDoesNotConfuseZeroWithMissing() {
        Game game = initAndCreateGame();
        Player player = game.getPlayers().get(1);
        readOffer(player, "Fight with Fire", null);
        readOffer(player, "Breath of Darigaaz", null);
        readOffer(player, "Parting Gust", null);
        readOffer(player, "Archangel of Wrath", null);
        SpellAbility spell = spell(player, "Burst Lightning");
        List<OptionalCostValue> costs = GameActionUtil.getOptionalCostValues(spell);
        assertNull(CastOfferEffect.inspect(spell, List.of()));
        spell.setSVar("WasKicked", "Count$Kicked.4.0");
        assertEquals(CastOfferEffect.inspect(spell, costs), new CastOfferEffect(0, 4, 0));
        spell.setSVar("WasKicked", "Count$Kicked.4.X");
        assertNull(CastOfferEffect.inspect(spell, costs));
        spell.setSVar("WasKicked", "Count$Kicked.4.2/Plus.1");
        assertNull(CastOfferEffect.inspect(spell, costs));
        SpellAbility torch = spell(player, "Torch the Tower");
        List<OptionalCostValue> bargain = GameActionUtil.getOptionalCostValues(torch);
        assertNull(CastOfferEffect.inspect(spell, bargain));
        torch.getSubAbility().putParam("Defined", "Opponent");
        assertNull(CastOfferEffect.inspect(torch, bargain));
    }

    @Test
    public void aFreeCastCopyKeepsItsComparisonAndItsActualOptionalCost() {
        Player player = initAndCreateGame().getPlayers().get(1);
        SpellAbility free = spell(player, "Burst Lightning").copyWithNoManaCost();
        List<OptionalCostValue> offered = GameActionUtil.getOptionalCostValues(free);
        assertEquals(CastOfferEffect.inspect(free, offered), new CastOfferEffect(2, 4, 0));
        assertEquals(free.getPayCosts().getTotalMana().getCMC(), 0);
        assertEquals(offered.get(0).getCost().getTotalMana().getCMC(), 4);
    }

    private void readOffer(Player player, String name, CastOfferEffect expected) {
        SpellAbility spell = spell(player, name);
        List<OptionalCostValue> offer = GameActionUtil.getOptionalCostValues(spell);
        String payable = spell.getPayCosts().toSimpleString();
        int hand = player.getCardsIn(ZoneType.Hand).size();
        int battlefield = player.getCardsIn(ZoneType.Battlefield).size();
        int library = player.getCardsIn(ZoneType.Library).size();
        int stack = player.getGame().getStack().size();
        int life = player.getLife();
        var mana = player.getManaPool().totalMana();
        var flags = StreamSupport.stream(spell.getOptionalCosts().spliterator(), false).collect(Collectors.toList());
        long rng = MyRandom.callCount();

        assertEquals(CastOfferEffect.inspect(spell, offer), expected);
        assertEquals(CastOfferEffect.inspect(spell, offer), expected);
        assertEquals(MyRandom.callCount(), rng);
        assertEquals(player.getGame().getStack().size(), stack);
        assertEquals(player.getCardsIn(ZoneType.Hand).size(), hand);
        assertEquals(player.getCardsIn(ZoneType.Battlefield).size(), battlefield);
        assertEquals(player.getCardsIn(ZoneType.Library).size(), library);
        assertEquals(player.getLife(), life);
        assertEquals(player.getManaPool().totalMana(), mana);
        assertEquals(StreamSupport.stream(spell.getOptionalCosts().spliterator(), false).collect(Collectors.toList()), flags);
        assertEquals(spell.getPayCosts().toSimpleString(), payable);
        assertEquals(
                GameActionUtil.getOptionalCostValues(spell).stream().map(Object::toString).collect(Collectors.toList()),
                offer.stream().map(Object::toString).collect(Collectors.toList()));
    }

    private SpellAbility spell(Player player, String name) {
        SpellAbility spell = addCardToZone(name, player, ZoneType.Hand).getFirstSpellAbility();
        spell.setActivatingPlayer(player);
        return spell;
    }
}
