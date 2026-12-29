package forge.ai.ability;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import com.google.common.collect.Lists;

import forge.ai.AITest;
import forge.ai.AiCostDecision;
import forge.ai.LobbyPlayerAi;
import forge.ai.PlayerControllerAi;
import forge.deck.Deck;
import forge.game.Game;
import forge.game.GameRules;
import forge.game.GameStage;
import forge.game.GameType;
import forge.game.Match;
import forge.game.card.Card;
import forge.game.cost.Cost;
import forge.game.cost.CostPayment;
import forge.game.keyword.Keyword;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.player.RegisteredPlayer;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import forge.util.collect.FCollectionView;

import org.testng.annotations.Test;
import static org.testng.Assert.assertEquals;

public class FirstYesEndsChoiceTest extends AITest {

    @Test
    public void aiOpponentsPlayOnAfterTheFirstAccepts() {
        Game game = newGame(4);
        Player owner = game.getPlayers().get(1);
        Card top = stackLibraries(game, owner, "Mountain");

        playUpkeep(game, owner);

        assertEquals(top.getZone().getZoneType(), ZoneType.Graveyard);
    }

    @Test
    public void everyOpponentDeclines() {
        assertUpkeep(4, -1, 3);
    }

    @Test
    public void noOneIsAskedAfterAnOpponentAccepts() {
        assertUpkeep(4, 0, 1);
        assertUpkeep(4, 1, 2);
        assertUpkeep(4, 2, 3);
    }

    @Test
    public void onlyOpponentAcceptsOrDeclines() {
        assertUpkeep(2, -1, 1);
        assertUpkeep(2, 0, 1);
    }

    @Test
    public void distantMemoriesAsksNoOneAfterAnOpponentAccepts() {
        assertDistantMemories(0, 1);
        assertDistantMemories(1, 2);
        assertDistantMemories(-1, 3);
    }

    @Test
    public void wormsOfTheEarthAsksNoOneAfterAPlayerPaysWithLands() {
        assertWorms("SacTwoLands", 0, 1);
        assertWorms("SacTwoLands", 1, 2);
    }

    @Test
    public void wormsOfTheEarthAsksNoOneAfterAPlayerTakesTheDamage() {
        assertWorms("DealDmg", 0, 1);
        assertWorms("DealDmg", 2, 3);
    }

    @Test
    public void wormsOfTheEarthAsksEveryoneWhileNoOnePays() {
        assertWorms("DealDmg", -1, 4);
    }

    @Test
    public void wormsOfTheEarthStaysPayableOnceItHasLeft() {
        assertWorms("SacTwoLands", 1, 2, worms -> worms.getGame().getAction().moveToGraveyard(worms, null));
    }

    @Test
    public void indestructibleWormsOfTheEarthAsksNoOneAfterAPayment() {
        assertWorms("DealDmg", 0, 1, worms -> worms.addChangedCardKeywords(
                Lists.newArrayList("Indestructible"), null, false, worms.getGame().getNextTimestamp(), null));
    }

    private void assertDistantMemories(int acceptor, int expectedAsked) {
        Game game = newGame(4);
        Player caster = game.getPlayers().get(1);
        Card spell = addCardToZone("Distant Memories", caster, ZoneType.Hand);
        for (int i = 0; i < 4; i++) {
            addCardToZone("Runeclaw Bear", caster, ZoneType.Library);
        }
        List<Player> opponents = new ArrayList<>(caster.getOpponents());
        List<Player> asked = new ArrayList<>();
        Player accepts = acceptor < 0 ? null : opponents.get(acceptor);
        for (Player p : opponents) {
            answer(game, p, p == accepts, asked);
        }

        SpellAbility sa = spell.getFirstSpellAbility();
        sa.setActivatingPlayer(caster);
        game.getStack().addAndUnfreeze(sa);
        game.getStack().resolveStack();

        assertEquals(asked, opponents.subList(0, expectedAsked));
        assertEquals(caster.getCardsIn(ZoneType.Hand).size(), accepts == null ? 3 : 1);
    }

    /** payer counts all players in the order they are asked; -1 for none */
    private void assertWorms(String choice, int payer, int expectedAsked) {
        assertWorms(choice, payer, expectedAsked, null);
    }

    /** inResponse happens to Worms of the Earth while its trigger is on the stack */
    private void assertWorms(String choice, int payer, int expectedAsked, Consumer<Card> inResponse) {
        Game game = newGame(4);
        Player owner = game.getPlayers().get(1);
        Card worms = addCard("Worms of the Earth", owner);
        List<Player> players = new ArrayList<>(game.getPlayersInTurnOrder(owner));
        List<Player> asked = new ArrayList<>();
        Player pays = payer < 0 ? null : players.get(payer);
        for (Player p : players) {
            addCards("Swamp", 2, p);
            fillLibrary(p, 3);
            player(game, p, choice, p == pays, asked);
        }

        game.getPhaseHandler().devModeSet(PhaseType.UNTAP, owner);
        for (int i = 0; i < 100 && game.getStack().isEmpty(); i++) {
            game.getPhaseHandler().mainLoopStep();
        }
        if (inResponse != null) {
            inResponse.accept(worms);
        }
        finishUpkeep(game);

        assertEquals(asked, players.subList(0, expectedAsked));
        boolean survives = pays == null || worms.hasKeyword(Keyword.INDESTRUCTIBLE);
        assertEquals(game.getCardsIn(ZoneType.Battlefield).stream().anyMatch(c -> c.getName().equals("Worms of the Earth")),
                survives);
        for (Player p : players) {
            boolean paid = p == pays;
            assertEquals(p.getLife(), paid && choice.equals("DealDmg") ? 15 : 20);
            assertEquals(p.getCardsIn(ZoneType.Battlefield).stream().filter(c -> c.isLand()).count(),
                    paid && choice.equals("SacTwoLands") ? 0L : 2L);
        }

        if (pays != null && survives) {
            // the payment counts for one trigger only
            playUpkeep(game, game.getPlayers().get(2));
            assertEquals(asked.size(), expectedAsked * 2);
        }
    }

    private void player(Game game, Player player, String choice, boolean pay, List<Player> asked) {
        player.dangerouslySetController(new PlayerControllerAi(game, player, player.getLobbyPlayer()) {
            @Override
            public List<SpellAbility> chooseSpellAbilitiesForEffect(List<SpellAbility> spells, SpellAbility sa,
                    String title, int num, Map<String, Object> params) {
                asked.add(player);
                String wanted = choice.equals("DealDmg") ? "deal 5 damage" : "Sacrifice two lands";
                for (SpellAbility option : spells) {
                    if (option.getDescription().contains(wanted)) {
                        return Lists.newArrayList(option);
                    }
                }
                throw new IllegalStateException("choice missing: " + spells);
            }

            @Override
            public boolean payCostToPreventEffect(Cost cost, SpellAbility sa, boolean alreadyPaid,
                    FCollectionView<Player> allPayers) {
                return pay && new CostPayment(cost, sa).payComputerCosts(new AiCostDecision(player, sa, true));
            }
        });
    }

    /** acceptor counts opponents in turn order after Sin Prodder's controller; -1 for none */
    private void assertUpkeep(int players, int acceptor, int expectedAsked) {
        Game game = newGame(players);
        Player owner = game.getPlayers().get(1);
        Card top = stackLibraries(game, owner, "Runeclaw Bear");
        List<Player> opponents = new ArrayList<>(owner.getOpponents());
        List<Player> asked = new ArrayList<>();
        Player accepts = acceptor < 0 ? null : opponents.get(acceptor);
        for (Player p : opponents) {
            answer(game, p, p == accepts, asked);
        }

        playUpkeep(game, owner);

        assertEquals(asked, opponents.subList(0, expectedAsked));
        assertEquals(top.getZone().getZoneType(), accepts == null ? ZoneType.Hand : ZoneType.Graveyard);
        for (Player p : opponents) {
            assertEquals(p.getLife(), p == accepts ? 18 : 20);
        }
    }

    private void answer(Game game, Player player, boolean accept, List<Player> asked) {
        player.dangerouslySetController(new PlayerControllerAi(game, player, player.getLobbyPlayer()) {
            @Override
            public List<SpellAbility> chooseSpellAbilitiesForEffect(List<SpellAbility> spells, SpellAbility sa,
                    String title, int num, Map<String, Object> params) {
                asked.add(player);
                for (SpellAbility choice : spells) {
                    if (choice.getDescription().equals("No") != accept) {
                        return Lists.newArrayList(choice);
                    }
                }
                throw new IllegalStateException("choice missing: " + spells);
            }
        });
    }

    private Card stackLibraries(Game game, Player owner, String top) {
        addCard("Sin Prodder", owner);
        Card card = addCardToZone(top, owner, ZoneType.Library);
        for (Player p : game.getPlayers()) {
            fillLibrary(p, 3);
        }
        return card;
    }

    private void playUpkeep(Game game, Player owner) {
        game.getPhaseHandler().devModeSet(PhaseType.UNTAP, owner);
        finishUpkeep(game);
    }

    private void finishUpkeep(Game game) {
        for (int i = 0; i < 100 && !game.getPhaseHandler().is(PhaseType.DRAW); i++) {
            game.getPhaseHandler().mainLoopStep();
        }
        assertEquals(game.getPhaseHandler().getPhase(), PhaseType.DRAW);
    }

    private Game newGame(int count) {
        initAndCreateGame();
        List<RegisteredPlayer> players = Lists.newArrayList();
        for (int i = 0; i < count; i++) {
            players.add(new RegisteredPlayer(new Deck()).setPlayer(new LobbyPlayerAi("p" + i, null)));
        }
        GameRules rules = new GameRules(GameType.Constructed);
        Game game = new Game(players, rules, new Match(rules, players, "Test"));
        game.setAge(GameStage.Play);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, game.getPlayers().get(1));
        game.getPhaseHandler().onStackResolved();
        return game;
    }
}
