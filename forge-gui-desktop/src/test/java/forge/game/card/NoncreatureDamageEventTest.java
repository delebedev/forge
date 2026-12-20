package forge.game.card;

import static org.testng.AssertJUnit.assertEquals;

import java.util.ArrayList;
import java.util.List;

import org.testng.annotations.Test;

import com.google.common.eventbus.Subscribe;

import forge.ai.AITest;
import forge.game.Game;
import forge.game.GameEntityCounterTable;
import forge.game.event.DamageSourceKind;
import forge.game.event.GameEventCardDamaged;
import forge.game.event.GameEventCardDamaged.DamageType;
import forge.game.player.Player;

/** Damage to a planeswalker or battle is reported like damage to a creature (rules 120.3c, 120.3h). */
public class NoncreatureDamageEventTest extends AITest {

    public static final class DamageListener {
        final List<GameEventCardDamaged> events = new ArrayList<>();

        @Subscribe
        public void onDamaged(final GameEventCardDamaged e) {
            events.add(e);
        }
    }

    private static List<GameEventCardDamaged> damageTo(final DamageListener listener, final Card card) {
        final List<GameEventCardDamaged> result = new ArrayList<>();
        for (final GameEventCardDamaged e : listener.events) {
            if (e.card().getId() == card.getId()) {
                result.add(e);
            }
        }
        return result;
    }

    @Test
    public void damageToPlaneswalkerBattleAndCreatureFiresOneEventEach() {
        final Game game = initAndCreateGame();
        final Player attacker = game.getPlayers().get(0);
        final Player defender = game.getPlayers().get(1);
        final Card goblin = addCard("Raging Goblin", attacker);
        final Card liliana = addCard("Liliana of the Veil", defender);
        liliana.setCounters(CounterEnumType.LOYALTY, 3);
        final Card battle = addCard("Invasion of Zendikar", attacker);
        battle.setCounters(CounterEnumType.DEFENSE, 3);
        battle.setProtectingPlayer(defender);
        final Card bears = addCard("Grizzly Bears", defender);

        final DamageListener listener = new DamageListener();
        game.subscribeToEvents(listener);

        final CardDamageTable combat = new CardDamageTable();
        combat.put(goblin, liliana, 1);
        game.getAction().dealDamage(true, combat, new CardDamageTable(), new GameEntityCounterTable(), null);
        final CardDamageTable noncombat = new CardDamageTable();
        noncombat.put(goblin, battle, 1);
        noncombat.put(goblin, bears, 1);
        game.getAction().dealDamage(false, noncombat, new CardDamageTable(), new GameEntityCounterTable(), null);

        assertEquals("loyalty removed", 2, liliana.getCounters(CounterEnumType.LOYALTY));
        assertEquals("defense removed", 2, battle.getCounters(CounterEnumType.DEFENSE));

        final List<GameEventCardDamaged> toLiliana = damageTo(listener, liliana);
        assertEquals("one event for the planeswalker", 1, toLiliana.size());
        assertEquals(DamageType.LoyaltyLoss, toLiliana.get(0).type());
        assertEquals(DamageSourceKind.Combat, toLiliana.get(0).sourceKind());
        assertEquals(goblin.getId(), toLiliana.get(0).source().getId());
        assertEquals(1, toLiliana.get(0).amount());

        final List<GameEventCardDamaged> toBattle = damageTo(listener, battle);
        assertEquals("one event for the battle", 1, toBattle.size());
        assertEquals(DamageType.Normal, toBattle.get(0).type());
        assertEquals(DamageSourceKind.SpellOrAbility, toBattle.get(0).sourceKind());

        final List<GameEventCardDamaged> toBears = damageTo(listener, bears);
        assertEquals("still one event for the creature", 1, toBears.size());
        assertEquals(DamageType.Normal, toBears.get(0).type());
    }
}
