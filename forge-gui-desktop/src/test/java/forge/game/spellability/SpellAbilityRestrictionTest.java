package forge.game.spellability;

import static org.testng.AssertJUnit.assertFalse;
import static org.testng.AssertJUnit.assertNull;

import java.util.List;

import org.testng.annotations.Test;

import com.google.common.collect.Lists;

import forge.ai.AITest;
import forge.ai.LobbyPlayerAi;
import forge.deck.Deck;
import forge.game.Game;
import forge.game.GameRules;
import forge.game.GameType;
import forge.game.Match;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.player.RegisteredPlayer;
import forge.game.zone.ZoneType;

public class SpellAbilityRestrictionTest extends AITest {

    /** A game whose first turn has not begun, as while opening hands are dealt. */
    private Game createGameBeforeFirstTurn() {
        final List<RegisteredPlayer> players = Lists.newArrayList();
        players.add(new RegisteredPlayer(new Deck()).setPlayer(new LobbyPlayerAi("p2", null)));
        players.add(new RegisteredPlayer(new Deck()).setPlayer(new LobbyPlayerAi("p1", null)));
        final GameRules rules = new GameRules(GameType.Constructed);
        return new Game(players, rules, new Match(rules, players, "Test"));
    }

    @Test
    public void opponentTurnSpellIsNotPlayableBeforeTheFirstTurn() {
        final Game game = createGameBeforeFirstTurn();
        final Player player = game.getPlayers().get(0);
        final Card gambit = addCardToZone("Illusionist's Gambit", player, ZoneType.Hand);
        final SpellAbility spell = gambit.getFirstSpellAbility();
        spell.setActivatingPlayer(player);

        assertNull(game.getPhaseHandler().getPlayerTurn());
        assertFalse(spell.getRestrictions().checkTimingRestrictions(gambit, spell));
        assertFalse(spell.canPlay());
    }
}
