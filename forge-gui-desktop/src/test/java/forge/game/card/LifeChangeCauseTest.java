package forge.game.card;

import static org.testng.AssertJUnit.assertEquals;
import static org.testng.AssertJUnit.assertFalse;
import static org.testng.AssertJUnit.assertNull;
import static org.testng.AssertJUnit.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.testng.annotations.Test;

import com.google.common.eventbus.Subscribe;

import forge.ai.AITest;
import forge.game.Game;
import forge.game.GameEntityCounterTable;
import forge.game.ability.ApiType;
import forge.game.event.GameEventPlayerLivesChanged;
import forge.game.player.PlaySpellAbility;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

public class LifeChangeCauseTest extends AITest {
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

    @Test
    public void damageLossIsMarkedAndHasNoCause() {
        final GameEventPlayerLivesChanged change = castAndGetChange("Lava Spike", "Mountain", 1);
        assertEquals(-3, change.newLives() - change.oldLives());
        assertTrue(change.damage());
        assertNull(change.cause());
    }

    @Test
    public void effectLossNamesItsAbility() {
        final GameEventPlayerLivesChanged change = castAndGetChange("Sovereign's Bite", "Swamp", 2, 1);
        assertEquals(-3, change.newLives() - change.oldLives());
        assertFalse(change.damage());
        assertEquals(ApiType.LoseLife, change.cause().api());
        assertFalse(change.cause().costPayment());
    }

    @Test
    public void lifePaidForPhyrexianManaNamesTheSpell() {
        final GameEventPlayerLivesChanged change = castAndGetChange("Vault Skirge", "Plains", 1);
        assertEquals(-2, change.newLives() - change.oldLives());
        assertFalse(change.damage());
        assertTrue(change.cause().costPayment());
    }

    @Test
    public void onePaymentAndOneLossOfTheSameAbilityAreToldApart() {
        final Game game = initAndCreateGame();
        final Player payer = game.getPhaseHandler().getPlayerTurn();
        final Player opponent = game.getPlayers().get(0);
        fillLibrary(payer, 5);
        fillLibrary(opponent, 5);
        addCards("Plains", 1, payer);
        addCards("Swamp", 1, payer);
        final Card coinsmith = addCard("Underworld Coinsmith", payer);
        final SpellAbility ability = findSAWithPrefix(coinsmith, "{W}{B}, Pay 1 life");
        ability.setActivatingPlayer(payer);
        final Listener listener = new Listener();
        game.subscribeToEvents(listener);
        assertTrue(new PlaySpellAbility(payer.getController(), ability).playAbility(true, false, false));
        playUntilStackClear(game);

        assertEquals(2, listener.changes.size());
        final GameEventPlayerLivesChanged paid = listener.changes.get(0);
        final GameEventPlayerLivesChanged lost = listener.changes.get(1);
        assertEquals(payer.getId(), paid.player().getId());
        assertTrue(paid.cause().costPayment());
        assertEquals(opponent.getId(), lost.player().getId());
        assertFalse(lost.cause().costPayment());
        assertEquals(coinsmith.getId(), paid.cause().sourceCardId());
        assertEquals(coinsmith.getId(), lost.cause().sourceCardId());
    }

    @Test
    public void effectGainNamesItsAbility() {
        final GameEventPlayerLivesChanged change = castAndGetChange("Angel's Mercy", "Plains", 4);
        assertEquals(7, change.newLives() - change.oldLives());
        assertFalse(change.damage());
        assertEquals(ApiType.GainLife, change.cause().api());
        assertFalse(change.cause().costPayment());
        assertEquals(change.gainSourceId(), change.cause().sourceCardId());
    }

    private GameEventPlayerLivesChanged castAndGetChange(final String name, final String land, final int lands) {
        return castAndGetChange(name, land, lands, 0);
    }

    /** Casts the spell and returns the first of its life changes; others is how many follow it. */
    private GameEventPlayerLivesChanged castAndGetChange(final String name, final String land, final int lands,
            final int others) {
        final Game game = initAndCreateGame();
        final Player caster = game.getPhaseHandler().getPlayerTurn();
        final Player opponent = game.getPlayers().get(0);
        fillLibrary(caster, 5);
        fillLibrary(opponent, 5);
        addCards(land, lands, caster);
        final Card card = addCardToZone(name, caster, ZoneType.Hand);
        final SpellAbility spell = card.getSpellAbilities().get(0);
        spell.setActivatingPlayer(caster);
        if (spell.usesTargeting()) {
            spell.getTargets().add(opponent);
        }
        final Listener listener = new Listener();
        game.subscribeToEvents(listener);
        assertTrue(new PlaySpellAbility(caster.getController(), spell).playAbility(true, false, false));
        playUntilStackClear(game);

        assertEquals(1 + others, listener.changes.size());
        final GameEventPlayerLivesChanged change = listener.changes.get(0);
        if (!change.damage()) {
            assertEquals(card.getId(), change.cause().sourceCardId());
            assertEquals(spell.getId(), change.cause().rootAbilityId());
        }
        return change;
    }
}
