package forge.game.spellability;

import forge.ai.AITest;
import forge.ai.ComputerUtil;
import forge.card.CardStateName;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.cost.CostDiscard;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.zone.ZoneType;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import java.util.List;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

public class CompetingAlternativeCostsTest extends AITest {
    @DataProvider
    public Object[][] splitCasts() {
        return new Object[][] {
                {CardStateName.LeftSplit, 2, "Access Maze"},
                {CardStateName.RightSplit, 1, "Access Maze"},
                {CardStateName.Original, 3, "Access Maze"},
                {CardStateName.LeftSplit, 2, "Dream Halls"},
                {CardStateName.RightSplit, 1, "Dream Halls"},
                {CardStateName.Original, 3, "Dream Halls"},
                {CardStateName.LeftSplit, 2, "printed"},
                {CardStateName.RightSplit, 1, "printed"},
                {CardStateName.Original, 3, "printed"}
        };
    }

    @Test(dataProvider = "splitCasts")
    public void splitSpellPaysOnlyItsChosenCost(CardStateName face, int manaValue, String payment) {
        Game game = initAndCreateGame();
        Player caster = game.getPlayers().get(1);
        Player opponent = game.getPlayers().get(0);
        castAccessMaze(caster);
        addCard("Dream Halls", caster);
        addCards("Mountain", 2, caster);
        addCard("Plains", caster);
        Card mine = addCard("Howling Mine", opponent);
        Card anthem = addCard("Glorious Anthem", opponent);
        addCardToZone("Raging Goblin", caster, ZoneType.Hand);
        addCardToZone("Savannah Lions", caster, ZoneType.Hand);
        Card split = addCardToZone("Wear // Tear", caster, ZoneType.Hand);
        Card probe = addCardToZone("Shock", caster, ZoneType.Hand);
        game.getAction().checkStateEffects(true);

        List<SpellAbility> offers = split.getAllPossibleAbilities(caster, true).stream()
                .filter(sa -> sa.getCardStateName() == face).toList();
        boolean useMaze = payment.equals("Access Maze");
        boolean useDreamHalls = payment.equals("Dream Halls");
        SpellAbility selected = offers.stream().filter(sa -> switch (payment) {
            case "Access Maze" -> grantedBy(sa, payment);
            case "Dream Halls" -> sa.getMayPlay() == null
                    && sa.getPayCosts().getCostPartByType(CostDiscard.class) != null;
            default -> sa.isBasicSpell();
        }).findFirst().orElseThrow();
        int life = caster.getLife();
        long tapped = tappedLands(caster);
        selected.getTargets().add(face == CardStateName.RightSplit ? anthem : mine);
        if (face == CardStateName.Original) {
            selected.getSubAbility().getTargets().add(anthem);
        }
        castAndResolve(caster, selected);
        assertEquals(caster.getLife(), life - (useMaze ? manaValue : 0), "life paid");
        assertEquals(caster.getCardsIn(ZoneType.Hand).size(), useDreamHalls ? 2 : 3,
                "only Dream Halls should discard");
        assertEquals(tappedLands(caster) - tapped, payment.equals("printed") ? manaValue : 0L, "mana paid");
        assertEquals(countCardsWithName(game, "Howling Mine"), face == CardStateName.RightSplit ? 1 : 0);
        assertEquals(countCardsWithName(game, "Glorious Anthem"), face == CardStateName.LeftSplit ? 1 : 0);
        assertEquals(probe.getAllPossibleAbilities(caster, true).stream().anyMatch(sa -> grantedBy(sa, "Access Maze")),
                !useMaze, "only the life cast uses the once-per-turn permission");
        assertEquals(offers.size(), 3, "printed, discard, and life choices");
    }

    @Test
    public void zonePermissionCanCombineWithAnAlternativeCost() {
        Game game = initAndCreateGame();
        Player caster = game.getPlayers().get(1);
        Player opponent = game.getPlayers().get(0);
        addCard("Dream Halls", caster);
        addCard("Experimental Frenzy", caster);
        addCardToZone("Raging Goblin", caster, ZoneType.Hand);
        Card shock = addCardToZone("Shock", caster, ZoneType.Library);
        game.getAction().checkStateEffects(true);

        SpellAbility selected = shock.getAllPossibleAbilities(caster, true).stream()
                .filter(sa -> grantedBy(sa, "Experimental Frenzy")).findFirst().orElseThrow();
        selected.getTargets().add(opponent);
        castAndResolve(caster, selected);
        assertEquals(opponent.getLife(), 18);
        assertTrue(caster.getCardsIn(ZoneType.Hand).isEmpty());
    }

    @Test
    public void freeCastStillPaysGenuineAdditionalCosts() {
        castWithAdditionalDiscard("Omniscience", 0);
    }

    @Test
    public void lifeCastStillPaysGenuineAdditionalCosts() {
        castWithAdditionalDiscard("Access Maze", 2);
    }

    private void castWithAdditionalDiscard(String grant, int lifeCost) {
        Game game = initAndCreateGame();
        Player caster = game.getPlayers().get(1);
        addCard("Dream Halls", caster);
        if (lifeCost == 0) {
            addCard(grant, caster);
        } else {
            castAccessMaze(caster);
        }
        addCardToZone("Mountain", caster, ZoneType.Hand);
        addCardToZone("Plains", caster, ZoneType.Hand);
        addCardToZone("Raging Goblin", caster, ZoneType.Hand);
        fillLibrary(caster, 3);
        Card reunion = addCardToZone("Cathartic Reunion", caster, ZoneType.Hand);
        game.getAction().checkStateEffects(true);

        SpellAbility selected = reunion.getAllPossibleAbilities(caster, true).stream()
                .filter(sa -> grantedBy(sa, grant)).findFirst().orElseThrow();
        int life = caster.getLife();
        castAndResolve(caster, selected);
        assertEquals(caster.getLife(), life - lifeCost);
        assertEquals(caster.getCardsIn(ZoneType.Graveyard).size(), 3, "spell and two discarded cards");
        assertEquals(caster.getCardsIn(ZoneType.Hand).size(), 4, "one card kept and three drawn");
    }

    private void castAccessMaze(Player caster) {
        addCards("Swamp", 7, caster);
        Card room = addCardToZone("Cramped Vents // Access Maze", caster, ZoneType.Hand);
        SpellAbility maze = room.getAllPossibleAbilities(caster, true).stream()
                .filter(sa -> sa.getCardStateName() == CardStateName.RightSplit).findFirst().orElseThrow();
        castAndResolve(caster, maze);
        assertEquals(countCardsWithName(caster.getGame(), "Access Maze"), 1);
    }

    private static void castAndResolve(Player caster, SpellAbility selected) {
        Game game = caster.getGame();
        assertTrue(ComputerUtil.handlePlayingSpellAbility(caster, selected, null), "native cast");
        assertEquals(game.getStack().peekAbility().getHostCard().getId(), selected.getHostCard().getId());
        game.getStack().resolveStack();
        game.getAction().checkStateEffects(true);
        assertTrue(game.getStack().isEmpty(), "cast resolved");
        assertEquals(game.getPhaseHandler().getPriorityPlayer(), caster);
        assertTrue(game.getPhaseHandler().is(PhaseType.MAIN1));
    }

    private static boolean grantedBy(SpellAbility sa, String host) {
        return sa.getMayPlay() != null && sa.getMayPlay().getHostCard().getName().equals(host);
    }

    private static long tappedLands(Player caster) {
        return caster.getCardsIn(ZoneType.Battlefield).stream().filter(c -> c.isLand() && c.isTapped()).count();
    }
}
