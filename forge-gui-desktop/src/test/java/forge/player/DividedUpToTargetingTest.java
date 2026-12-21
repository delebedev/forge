package forge.player;

import java.lang.reflect.Proxy;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

import forge.ai.AITest;
import forge.game.Game;
import forge.game.GameEntity;
import forge.game.GameEntityView;
import forge.game.GameObject;
import forge.game.ability.AbilityFactory;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.gui.interfaces.IGuiGame;

/**
 * "Distribute up to N among any number of targets": the player picks the total
 * after choosing targets, so a total below N must not leave the targeting unfinished.
 */
public class DividedUpToTargetingTest extends AITest {

    @Test
    public void unevenSplitBelowTheMaximumKeepsTheTargets() {
        Allocation result = divide(4, 3, 2, 1);
        assertTrue(result.chosen);
        assertEquals(result.first, Integer.valueOf(2));
        assertEquals(result.second, Integer.valueOf(1));
    }

    @Test
    public void unevenSplitOfTheMaximumKeepsTheTargets() {
        Allocation result = divide(4, 4, 3, 1);
        assertTrue(result.chosen);
        assertEquals(result.first, Integer.valueOf(3));
        assertEquals(result.second, Integer.valueOf(1));
    }

    @Test
    public void oneEachBelowTheMaximumKeepsTheTargets() {
        Allocation result = divide(4, 2, 1, 1);
        assertTrue(result.chosen);
        assertEquals(result.first, Integer.valueOf(1));
        assertEquals(result.second, Integer.valueOf(1));
    }

    private record Allocation(boolean chosen, Integer first, Integer second) { }

    private Allocation divide(int lifeGained, int chosenTotal, int firstShare, int secondShare) {
        Game game = initAndCreateGame();
        Player p = game.getPlayers().get(1);
        Card lathiel = addCard("Lathiel, the Bounteous Dawn", p);
        Card first = addCard("Grizzly Bears", p);
        Card second = addCard("Hill Giant", game.getPlayers().get(0));
        p.setLifeGainedThisTurn(lifeGained);

        SpellAbility sa = AbilityFactory.getAbility(lathiel.getSVar("TrigPutCounter"), lathiel);
        sa.setActivatingPlayer(p);
        sa.clearTargets();

        Map<GameEntityView, Integer> shares = new HashMap<>();
        shares.put(first.getView(), firstShare);
        shares.put(second.getView(), secondShare);
        PlayerControllerHuman controller = new PlayerControllerHuman(game, p, new LobbyPlayerHuman("human")) {
            @Override
            protected TargetSelectionResult selectTargetsInteractively(List<Card> validTargets, SpellAbility ability,
                    boolean mandatory, Integer numTargets, Collection<Integer> divisionValues,
                    Predicate<GameObject> filter, boolean mustTargetFiltered) {
                ability.getTargets().add(first);
                ability.getTargets().add(second);
                return new TargetSelectionResult(true, true);
            }

            @Override
            public int chooseNumber(SpellAbility ability, String title, int min, int max) {
                return chosenTotal;
            }
        };
        controller.setGui(guiAnswering(shares));

        boolean chosen = controller.chooseTargetsFor(sa);
        return new Allocation(chosen, sa.getDividedValue((GameEntity) first), sa.getDividedValue((GameEntity) second));
    }

    private static IGuiGame guiAnswering(Map<GameEntityView, Integer> shares) {
        return (IGuiGame) Proxy.newProxyInstance(IGuiGame.class.getClassLoader(), new Class<?>[] {IGuiGame.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("assignGenericAmount")) {
                        return new HashMap<Object, Integer>(shares);
                    }
                    Class<?> type = method.getReturnType();
                    if (type == boolean.class) {
                        return method.getName().equals("canPickStackTargets");
                    }
                    if (type == int.class) {
                        return 0;
                    }
                    return null;
                });
    }
}
