package forge.game.card;

import static org.testng.AssertJUnit.assertEquals;

import java.util.ArrayList;
import java.util.List;

import org.testng.annotations.Test;

import com.google.common.eventbus.Subscribe;

import forge.ai.AITest;
import forge.game.Game;
import forge.game.GameEntityCounterTable;
import forge.game.event.GameEventPlayerLivesChanged;
import forge.game.player.Player;

public class LifeGainSourceTest extends AITest {
    public static final class Listener {
        final List<GameEventPlayerLivesChanged> changes = new ArrayList<>();

        @Subscribe
        public void onChange(final GameEventPlayerLivesChanged event) {
            changes.add(event);
        }
    }

    @Test
    public void twoLifelinkAttackersReportTheirOwnGains() {
        final Game game = initAndCreateGame();
        final Player player = game.getPlayers().get(0);
        final Player opponent = game.getPlayers().get(1);
        final Card hawk = addCard("Healer's Hawk", player);
        final Card cat = addCard("Sacred Cat", player);
        final Listener listener = new Listener();
        game.subscribeToEvents(listener);

        final CardDamageTable damage = new CardDamageTable();
        damage.put(hawk, opponent, 1);
        damage.put(cat, opponent, 1);
        game.getAction().dealDamage(true, damage, new CardDamageTable(), new GameEntityCounterTable(), null);

        final List<Integer> sources = new ArrayList<>();
        for (final GameEventPlayerLivesChanged change : listener.changes) {
            if (change.newLives() > change.oldLives()) {
                assertEquals(player.getId(), change.player().getId());
                assertEquals(1, change.newLives() - change.oldLives());
                sources.add(change.gainSourceId());
            } else {
                assertEquals(0, change.gainSourceId());
            }
        }
        assertEquals(List.of(hawk.getId(), cat.getId()).stream().sorted().toList(), sources.stream().sorted().toList());
    }
}
