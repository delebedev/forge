package forge.ai;

import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.game.Game;
import forge.game.GameEntity;
import forge.game.GameEntityCounterTable;
import forge.game.GameRules;
import forge.game.GameType;
import forge.game.Match;
import forge.game.ability.AbilityUtils;
import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.combat.Combat;
import forge.game.phase.PhaseType;
import forge.game.player.DelayedReveal;
import forge.game.player.GameLossReason;
import forge.game.player.Player;
import forge.game.player.RegisteredPlayer;
import forge.game.spellability.SpellAbility;
import forge.game.zone.Zone;
import forge.game.zone.ZoneType;
import forge.gamemodes.match.LocalLobby;
import forge.item.PaperCard;
import forge.model.FModel;
import forge.util.collect.FCollectionView;
import org.apache.commons.lang3.StringUtils;
import org.testng.annotations.Test;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class ArchenemyCommanderTest extends AITest {
    private static final String MERCY = "You Are Unworthy of Mercy";
    private static final String UNTOUCHABLE = "I Am Untouchable";
    private static final List<String> SCHEME_NAMES = List.of(MERCY, UNTOUCHABLE, "All in Good Time",
            "All Shall Smolder in My Wake", "Because I Have Willed It", "Behold My Grandeur",
            "Bow to My Command", "Dance, Pathetic Marionette", "Delight in the Hunt",
            "Every Last Vestige Shall Rot");

    @Test(timeOut = 15000)
    public void bossTakesTheFirstTurnAndHeroesShareTheNext() {
        Game game = archenemyCommander();
        Player boss = game.getPlayers().get(3);
        List<Player> heroes = List.copyOf(game.getPlayers().subList(0, 3));
        assertEquals(game.getRules().getPoisonCountersToLose(), 10);

        game.getMatch().startGame(game, () -> {
            assertEquals(game.getStartingPlayer(), boss);
            assertEquals(game.getPhaseHandler().getPlayerTurn(), boss);
            assertEquals(game.getPhaseHandler().getActivePlayers().size(), 1);
            for (Player p : game.getPlayers()) {
                assertEquals(p.getLife(), 60);
            }
            Card allyHand = heroes.get(0).getCardsIn(ZoneType.Hand).getFirst();
            assertTrue(allyHand.getView().canBeShownTo(heroes.get(1).getView()));
            assertFalse(allyHand.getView().canBeShownTo(boss.getView()));

            Zone schemes = boss.getZone(ZoneType.SchemeDeck);
            assertEquals(schemes.size(), 10);
            assertTrue(ZoneType.SchemeDeck.isHidden());
            assertTrue(heroes.stream().allMatch(p -> p.getZone(ZoneType.SchemeDeck).isEmpty()));
            List<Card> order = new ArrayList<>(schemes.getCards());
            order.sort((a, b) -> Integer.compare(SCHEME_NAMES.indexOf(a.getName()), SCHEME_NAMES.indexOf(b.getName())));
            schemes.setCards(order);

            for (Player hero : heroes) {
                addCard("Grizzly Bears", hero);
            }

            playUntilPhase(game, PhaseType.MAIN1);
            assertEquals(boss.getCardsIn(ZoneType.Hand).size(), 8, "Archenemy draws on turn one");
            assertEquals(countCardsWithName(game, MERCY, ZoneType.Command), 1);
            assertEquals(schemes.size(), 9);
            playUntilPhase(game, PhaseType.COMBAT_BEGIN);
            assertEquals(countCardsWithName(game, MERCY, ZoneType.Command), 0);
            assertEquals(schemes.get(schemes.size() - 1).getName(), MERCY);
            assertTrue(heroes.stream().allMatch(p -> p.getCardsIn(ZoneType.Battlefield).isEmpty()));

            playUntilNextTurn(game);
            assertTrue(game.getPhaseHandler().getActivePlayers().containsAll(heroes));
            playUntilPhase(game, PhaseType.MAIN1);
            for (Player hero : heroes) {
                assertEquals(hero.getCardsIn(ZoneType.Hand).size(), 8, "Each hero draws on the shared turn");
            }

            playUntilNextTurn(game);
            assertEquals(game.getPhaseHandler().getPlayerTurn(), boss);
            playUntilPhase(game, PhaseType.COMBAT_BEGIN);
            assertEquals(countCardsWithName(game, UNTOUCHABLE, ZoneType.Command), 1);
            assertEquals(schemes.size(), 9, "Ongoing scheme stays on the table");

            Player hero = heroes.get(1);
            Card bear = addCard("Grizzly Bears", hero);
            hero.dangerouslySetController(new PassingController(hero) {
                @Override
                public void declareAttackers(Player player, Combat combat) {
                    combat.addAttacker(bear, boss);
                }
            });
            playUntilNextTurn(game);
            playUntilPhase(game, PhaseType.MAIN2);
            assertEquals(boss.getLife(), 58);
            assertEquals(countCardsWithName(game, UNTOUCHABLE, ZoneType.Command), 0);
            assertEquals(schemes.get(schemes.size() - 1).getName(), UNTOUCHABLE);

            boss.concede();
            game.getAction().checkGameOverCondition();
        });
    }

    @Test(timeOut = 15000)
    public void heroesCanCombineTheirBlocksAndShareOnlyLife() {
        Game game = archenemyCommander();
        Player attacked = game.getPlayers().get(0);
        Player firstBlocker = game.getPlayers().get(1);
        Player secondBlocker = game.getPlayers().get(2);
        Player boss = game.getPlayers().get(3);

        game.getMatch().startGame(game, () -> {
            game.getPhaseHandler().devModeSet(PhaseType.MAIN1, boss);
            Card attacker = addCard("Boggart Brute", boss);
            attacker.setSickness(false);
            boss.dangerouslySetController(new PassingController(boss) {
                @Override
                public void declareAttackers(Player player, Combat combat) {
                    combat.addAttacker(attacker, attacked);
                }
            });
            for (Player defender : List.of(firstBlocker, secondBlocker)) {
                Card bear = addCard("Grizzly Bears", defender);
                defender.dangerouslySetController(new PassingController(defender) {
                    @Override
                    public void declareBlockers(Player player, Combat combat) {
                        combat.addBlocker(attacker, bear);
                    }
                });
            }

            playUntilPhase(game, PhaseType.COMBAT_DECLARE_BLOCKERS);
            assertEquals(game.getPhaseHandler().getCombat().getBlockers(attacker).size(), 2);
            attacked.loseLife(4, false, false, null);
            assertEquals(firstBlocker.getLife(), 56);
            assertEquals(secondBlocker.getLife(), 56);
            assertEquals(boss.getLife(), 60);

            Card commander = boss.getCommanders().get(0);
            attacked.addDamageAfterPrevention(12, commander, null, true, new GameEntityCounterTable());
            firstBlocker.addDamageAfterPrevention(9, commander, null, true, new GameEntityCounterTable());
            assertEquals(attacked.getCommanderDamage(commander), 12);
            assertEquals(firstBlocker.getCommanderDamage(commander), 9);
            assertEquals(secondBlocker.getCommanderDamage(commander), 0);

            givePoison(boss, attacked, 6);
            givePoison(boss, firstBlocker, 4);
            game.getAction().checkGameOverCondition();
            assertFalse(game.isGameOver());
            assertEquals(attacked.getPoisonCounters(), 6);
            assertEquals(firstBlocker.getPoisonCounters(), 4);
            assertEquals(secondBlocker.getPoisonCounters(), 0);

            givePoison(boss, attacked, 4);
            game.getAction().checkGameOverCondition();
            assertTrue(game.isGameOver());
            assertTrue(boss.hasWon());
            assertEquals(attacked.getOutcome().lossState, GameLossReason.Poisoned);
            assertTrue(firstBlocker.hasLost());
            assertTrue(secondBlocker.hasLost());
        });
    }

    @Test
    public void poisonAndProliferateApplyToEachHeroIndependently() {
        Game game = archenemyCommander();
        Player boss = game.getPlayers().get(3);
        Player firstHero = game.getPlayers().get(0);
        Player secondHero = game.getPlayers().get(1);
        Player protectedHero = game.getPlayers().get(2);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, boss);
        addCard("Melira, Sylvok Outcast", protectedHero);

        givePoison(boss, firstHero, 6);
        givePoison(boss, secondHero, 4);
        givePoison(boss, protectedHero, 1);
        assertEquals(firstHero.getPoisonCounters(), 6);
        assertEquals(secondHero.getPoisonCounters(), 4);
        assertEquals(protectedHero.getPoisonCounters(), 0);
        assertEquals(boss.getOpponentsTotalPoisonCounters(), 10);

        boss.dangerouslySetController(new PassingController(boss) {
            @Override
            public <T extends GameEntity> List<T> chooseEntitiesForEffect(FCollectionView<T> options, int min,
                    int max, DelayedReveal reveal, SpellAbility sa, String title, Player related, Map<String, Object> params) {
                return new ArrayList<>(options);
            }
        });
        Card clasp = addCard("Contagion Clasp", boss);
        SpellAbility proliferate = clasp.getSpellAbilities().stream()
                .filter(sa -> sa.getApi() == ApiType.Proliferate).findFirst().orElseThrow();
        proliferate.setActivatingPlayer(boss);
        AbilityUtils.resolve(proliferate);
        assertEquals(firstHero.getPoisonCounters(), 7);
        assertEquals(secondHero.getPoisonCounters(), 5);
        assertEquals(protectedHero.getPoisonCounters(), 0);
    }

    @Test
    public void aiBlocksLethalPoisonAndCommanderDamageForItsTeam() {
        Game game = archenemyCommander();
        Player attacked = game.getPlayers().get(0);
        Player defender = game.getPlayers().get(1);
        Player boss = game.getPlayers().get(3);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, boss);
        Card blocker = addCard("Grizzly Bears", defender);
        AiController ai = ((PlayerControllerAi) defender.getController()).getAi();

        Card infect = addCard("Phyrexian Juggernaut", boss);
        givePoison(boss, attacked, 5);
        Combat poisonCombat = new Combat(boss);
        poisonCombat.addAttacker(infect, attacked);
        assertTrue(ComputerUtilCombat.lifeInSeriousDanger(defender, poisonCombat));
        ai.declareBlockersFor(defender, poisonCombat);
        assertTrue(poisonCombat.getBlockers(infect).contains(blocker));

        Card commander = addCard("Craw Wurm", boss);
        commander.setCommander(true);
        attacked.addDamageAfterPrevention(15, commander, null, true, new GameEntityCounterTable());
        Combat commanderCombat = new Combat(boss);
        commanderCombat.addAttacker(commander, attacked);
        ai.declareBlockersFor(defender, commanderCombat);
        assertTrue(commanderCombat.getBlockers(commander).contains(blocker));
    }

    @Test(timeOut = 15000)
    public void aiBouncesTheAttackerThatThreatensAnAllyWithPoison() {
        Game game = archenemyCommander();
        Player attacked = game.getPlayers().get(0);
        Player ally = game.getPlayers().get(1);
        Player boss = game.getPlayers().get(3);
        game.getMatch().startGame(game, () -> {
            givePoison(boss, attacked, 3);
            Card infect = addCard("Phyrexian Juggernaut", boss);
            Card titan = addCard("Grave Titan", boss);
            Combat combat = new Combat(boss);
            combat.addAttacker(infect, attacked);
            combat.addAttacker(titan, attacked);
            game.getPhaseHandler().setCombat(combat);

            assertFalse(BounceValue.savesTheCombat(ally, titan), "Bouncing the Titan leaves the poison threat");
            assertTrue(BounceValue.savesTheCombat(ally, infect));
            boss.concede();
            game.getAction().checkGameOverCondition();
        });
    }

    @Test
    public void twoHeroesHaveSeparateCommanderDamageInTheTooltip() {
        Game game = archenemyCommander(2);
        Player boss = game.getPlayers().get(2);
        Card commander = addCard("Craw Wurm", boss);
        commander.setCommander(true);
        game.getPlayers().get(0).addDamageAfterPrevention(12, commander, null, true, new GameEntityCounterTable());
        game.getPlayers().get(1).addDamageAfterPrevention(9, commander, null, true, new GameEntityCounterTable());

        String info = boss.getView().getCommanderInfo(commander.getView());
        assertEquals(StringUtils.countMatches(info, "Commander damage to"), 2, info);
    }

    @Test
    public void vanguardAndArchenemyCommanderAreMutuallyExclusive() {
        for (GameType last : List.of(GameType.Archenemy, GameType.Commander, GameType.Vanguard)) {
            LocalLobby lobby = new LocalLobby();
            for (GameType variant : List.of(GameType.Archenemy, GameType.Commander, GameType.Vanguard)) {
                if (variant != last) {
                    lobby.applyVariant(variant);
                }
            }
            lobby.applyVariant(last);
            assertTrue(lobby.hasVariant(GameType.Archenemy));
            assertEquals(lobby.hasVariant(GameType.Vanguard), last == GameType.Vanguard);
            assertEquals(lobby.hasVariant(GameType.Commander), last != GameType.Vanguard);
        }
    }

    private static void givePoison(Player boss, Player hero, int amount) {
        GameEntityCounterTable table = new GameEntityCounterTable();
        hero.addPoisonCounters(amount, boss, table);
        table.replaceCounterEffect(hero.getGame(), null);
    }

    private static Game archenemyCommander() {
        return archenemyCommander(3);
    }

    private static Game archenemyCommander(int heroCount) {
        Set<GameType> variants = EnumSet.of(GameType.Commander, GameType.Archenemy);
        GameRules rules = new GameRules(GameType.Commander);
        rules.setAppliedVariants(variants);
        List<PaperCard> schemes = new ArrayList<>();
        for (String name : SCHEME_NAMES) {
            schemes.add(FModel.getMagicDb().getVariantCards().getCard(name));
        }
        PaperCard mountain = FModel.getMagicDb().getCommonCards().getCard("Mountain");
        PaperCard commander = FModel.getMagicDb().getCommonCards().getCard("Krenko, Mob Boss");
        List<RegisteredPlayer> players = new ArrayList<>();
        for (int i = 0; i <= heroCount; i++) {
            Deck deck = new Deck();
            deck.getMain().add(mountain, 99);
            deck.getOrCreate(DeckSection.Commander).add(commander);
            boolean boss = i == heroCount;
            RegisteredPlayer p = RegisteredPlayer.forVariants(heroCount + 1, variants, deck, boss ? schemes : null, boss, null, null)
                    .setPlayer(new LobbyPlayerAi("Seat " + i, null));
            p.setTeamNumber(boss ? 2 : 1);
            players.add(p);
        }
        Game game = new Match(rules, players, "Archenemy Commander").createGame();
        for (Player p : game.getPlayers()) {
            p.dangerouslySetController(new PassingController(p));
            p.updateOpponentsForView();
        }
        return game;
    }

    private static class PassingController extends PlayerControllerAi {
        PassingController(Player p) {
            super(p.getGame(), p, p.getLobbyPlayer());
        }

        @Override
        public boolean mulliganKeepHand(Player firstPlayer, int cardsToReturn) {
            return true;
        }

        @Override
        public List<SpellAbility> chooseSpellAbilityToPlay() {
            return null;
        }
    }
}
