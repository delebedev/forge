package forge.game.spellability;

import forge.ai.AITest;
import forge.card.CardStateName;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.keyword.Keyword;
import forge.game.player.Player;
import forge.game.zone.ZoneType;
import org.testng.annotations.Test;

import java.util.List;
import java.util.stream.Collectors;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

public class FuseZoneTest extends AITest {
    @Test
    public void lierCanFlashBackEitherHalfButCannotFuse() {
        final Game game = initAndCreateGame();
        final Player player = game.getPlayers().get(1);
        addCard("Lier, Disciple of the Drowned", player);
        addCards("Forest", 4, player);
        addCards("Plains", 2, player);
        final Card split = addCardToZone("Alive // Well", player, ZoneType.Hand);
        game.getAction().checkStateEffects(true);

        final List<SpellAbility> hand = split.getAllPossibleAbilities(player, true);
        assertEquals(hand.stream().filter(sa -> sa.isKeyword(Keyword.FUSE))
                .map(sa -> sa.getPayCosts().getTotalMana().getCMC()).collect(Collectors.toList()), List.of(5));
        final SpellAbility well = hand.stream().filter(sa -> sa.getCardStateName() == CardStateName.RightSplit)
                .findFirst().orElseThrow();
        player.getController().playChosenSpellAbility(well);
        assertTrue(game.getStack().peekAbility().isSpell());
        game.getStack().resolveStack();
        game.getAction().checkStateEffects(true);

        final Card grave = player.getCardsIn(ZoneType.Graveyard).stream()
                .filter(c -> c.getName().equals("Alive // Well")).findFirst().orElseThrow();
        final List<SpellAbility> casts = grave.getAllPossibleAbilities(player, true);
        assertTrue(casts.stream().allMatch(sa -> sa.getAlternativeCost() == AlternativeCost.Flashback));
        assertEquals(casts.stream().map(sa -> sa.getPayCosts().getTotalMana().getCMC()).sorted()
                .collect(Collectors.toList()), List.of(1, 4));
    }
}
