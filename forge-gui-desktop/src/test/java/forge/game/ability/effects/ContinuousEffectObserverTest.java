package forge.game.ability.effects;

import static org.testng.AssertJUnit.assertEquals;
import static org.testng.AssertJUnit.assertFalse;
import static org.testng.AssertJUnit.assertTrue;

import java.util.ArrayList;
import java.util.List;

import forge.ai.AITest;
import forge.ai.ability.AnimateAi;
import forge.game.ContinuousEffectObserver.Application;
import forge.game.ContinuousEffectObserver.EndCondition;
import forge.game.ContinuousEffectObserver.Kind;
import forge.game.Game;
import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.player.PlaySpellAbility;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import org.testng.annotations.Test;

public class ContinuousEffectObserverTest extends AITest {
    @Test
    public void animationNamesItsProducerUntilTheSourceUntaps() {
        Game game = initAndCreateGame();
        Player player = game.getPhaseHandler().getPlayerTurn();
        addCards("Island", 2, player);
        Card blackstaff = addCard("The Blackstaff of Waterdeep", player);
        Card cookie = addCard("Tough Cookie", player);
        List<Application> applications = new ArrayList<>();
        game.getContinuousEffectObserver().setListener(applications::add);

        SpellAbility preview = ability(blackstaff, ApiType.Animate);
        preview.setActivatingPlayer(player);
        assertEquals(4, AnimateAi.becomeAnimated(cookie, preview).getNetPower());
        assertTrue(applications.isEmpty());

        play(blackstaff, ApiType.Animate, cookie);

        assertEquals(1, applications.size());
        Application effect = applications.get(0);
        assertEquals(blackstaff, effect.cause().getHostCard());
        assertEquals(cookie, effect.target());
        assertEquals(Kind.ANIMATION, effect.kind());
        assertEquals(EndCondition.WHILE_SOURCE_TAPPED, effect.endCondition());
        assertTrue(cookie.hasChangedCardTypes(effect.timestamp(), 0));
        assertTrue(cookie.getSetPTTable().contains(effect.timestamp(), 0L));
        assertEquals(4, cookie.getNetPower());

        game.getEndOfTurn().executeUntil();
        assertEquals(4, cookie.getNetPower());

        assertTrue(blackstaff.untap());
        assertFalse(cookie.hasChangedCardTypes(effect.timestamp(), 0));
        assertFalse(cookie.getSetPTTable().contains(effect.timestamp(), 0L));
        assertEquals(2, cookie.getNetPower());
    }

    @Test
    public void claimingTheSameCreatureTwiceInstallsTwoLayers() {
        Game game = initAndCreateGame();
        Player player = game.getPhaseHandler().getPlayerTurn();
        Player opponent = player.getOpponents().get(0);
        addCards("Mountain", 2, player);
        Card creature = addCard("Hopeful Initiate", opponent);
        Card first = addCardToZone("Claim the Firstborn", player, ZoneType.Hand);
        Card second = addCardToZone("Claim the Firstborn", player, ZoneType.Hand);
        List<Application> applications = new ArrayList<>();
        game.getContinuousEffectObserver().setListener(applications::add);

        play(first, ApiType.GainControl, creature);
        play(second, ApiType.GainControl, creature);

        assertEquals(2, applications.size());
        assertEquals(first.getId(), applications.get(0).cause().getHostCard().getId());
        assertEquals(second.getId(), applications.get(1).cause().getHostCard().getId());
        assertTrue(applications.get(0).timestamp() < applications.get(1).timestamp());
        for (Application effect : applications) {
            assertEquals(creature, effect.target());
            assertEquals(Kind.CONTROL, effect.kind());
            assertEquals(EndCondition.END_OF_TURN, effect.endCondition());
            assertTrue(creature.hasTemporaryController(effect.timestamp()));
        }
        assertEquals(player, creature.getController());

        game.getEndOfTurn().executeUntil();
        for (Application effect : applications) {
            assertFalse(creature.hasTemporaryController(effect.timestamp()));
        }
        assertEquals(opponent, creature.getController());
    }

    @Test
    public void aControlLayerEndsWhenItsCreatureLeavesTheBattlefield() {
        Game game = initAndCreateGame();
        Player player = game.getPhaseHandler().getPlayerTurn();
        addCard("Mountain", player);
        Card creature = addCard("Hopeful Initiate", player.getOpponents().get(0));
        Card claim = addCardToZone("Claim the Firstborn", player, ZoneType.Hand);
        List<Application> applications = new ArrayList<>();
        game.getContinuousEffectObserver().setListener(applications::add);

        play(claim, ApiType.GainControl, creature);

        assertEquals(1, applications.size());
        Application effect = applications.get(0);
        assertTrue(effect.target().hasTemporaryController(effect.timestamp()));
        assertTrue(game.getAction().destroy(creature, null, false, null));
        assertFalse(effect.target().hasTemporaryController(effect.timestamp()));
    }

    private SpellAbility ability(Card source, ApiType api) {
        return source.getSpellAbilities().stream().filter(it -> it.getApi() == api).findFirst().orElseThrow();
    }

    private void play(Card source, ApiType api, Card target) {
        Player player = source.getController();
        SpellAbility ability = ability(source, api);
        ability.setActivatingPlayer(player);
        assertTrue(ability.canTarget(target));
        ability.getTargets().add(target);
        assertTrue(new PlaySpellAbility(player.getController(), ability).playAbility(false, false, false));
        player.getGame().getStack().resolveStack();
    }
}
