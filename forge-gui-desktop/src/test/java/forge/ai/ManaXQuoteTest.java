package forge.ai;

import forge.game.Game;
import forge.game.ability.AbilityUtils;
import forge.game.card.Card;
import forge.game.card.CounterEnumType;
import forge.game.cost.Cost;
import forge.game.keyword.KeywordInterface;
import forge.game.player.PlaySpellAbility;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import org.testng.annotations.Test;

import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.testng.AssertJUnit.assertEquals;
import static org.testng.AssertJUnit.assertFalse;
import static org.testng.AssertJUnit.assertNull;
import static org.testng.AssertJUnit.assertTrue;

public class ManaXQuoteTest extends AITest {
    @Test
    public void actualCastQuotesManaLeftAfterMultikicker() {
        final Game game = initAndCreateGame();
        final Player payer = game.getPhaseHandler().getPlayerTurn();
        final List<Card> lands = addCards("Mountain", 5, payer);
        final SpellAbility spell = addCardToZone("Comet Storm", payer, ZoneType.Hand).getFirstSpellAbility();
        final PlayerControllerAi controller = new PlayerControllerAi(game, payer, payer.getLobbyPlayer()) {
            @Override
            public int chooseNumberForKeywordCost(SpellAbility sa, Cost cost, KeywordInterface keyword, String prompt, int max) {
                return 1;
            }

            @Override
            public Integer announceRequirements(SpellAbility cast, int min, int max, String title) {
                assertEquals("X", title);
                final Cost announced = cast.getPayCosts();
                assertEquals(new ManaXQuote(2, 0), ManaXQuote.forCast(cast, payer));
                assertEquals(announced, cast.getPayCosts());
                assertNull(cast.getXManaCostPaid());
                assertTrue(lands.stream().noneMatch(Card::isTapped));
                assertEquals(0, payer.getManaPool().totalMana());
                return 2;
            }

            @Override
            public boolean chooseTargetsFor(SpellAbility casting) {
                casting.getTargets().add(payer);
                casting.getTargets().add(payer.getSingleOpponent());
                return true;
            }
        };
        payer.dangerouslySetController(controller);
        assertTrue(PlaySpellAbility.playSpellAbility(controller, payer, spell));
        assertEquals(5, lands.stream().filter(Card::isTapped).count());
        assertEquals(Integer.valueOf(2), game.getStack().peekAbility().getXManaCostPaid());
        assertEquals(2, game.getStack().peekAbility().getTargets().size());
    }

    @Test
    public void reductionAndBoundAreIndependent() {
        final Game game = initAndCreateGame();
        final Player payer = game.getPhaseHandler().getPlayerTurn();
        addCards("Forest", 4, payer);
        final SpellAbility hydra = xSpell("Mistcutter Hydra", payer);
        assertEquals(new ManaXQuote(3, 0), ManaXQuote.forCast(hydra, payer));

        final Card zimone = addCard("Zimone, Infinite Analyst", payer);
        zimone.setCounters(CounterEnumType.P1P1, 3);
        assertEquals(new ManaXQuote(6, 3), ManaXQuote.forCast(hydra, payer));

        addCard("Phyrexian Altar", payer);
        assertEquals(new ManaXQuote(null, 3), ManaXQuote.forCast(hydra, payer));
    }

    @Test
    public void seesAnUnsettledDiscountBeforeTheSpellReachesTheStack() {
        final Game game = initAndCreateGame();
        final Player payer = game.getPhaseHandler().getPlayerTurn();
        addCards("Wastes", 2, payer);
        addCard("Inspiring Statuary", payer);
        final SpellAbility spell = addCardToZone("Kozilek's Command", payer, ZoneType.Hand).getFirstSpellAbility();
        spell.setActivatingPlayer(payer);
        assertEquals(new ManaXQuote(null, null), ManaXQuote.forCast(spell, payer));
    }

    @Test
    public void anOpponentsSharedManaCanPayForX() {
        final Game game = initAndCreateGame();
        final Player payer = game.getPhaseHandler().getPlayerTurn();
        addCards("Mountain", 2, payer);
        addCard("Mana Cache", payer.getSingleOpponent()).setCounters(CounterEnumType.CHARGE, 1);
        assertEquals(new ManaXQuote(null, 0), ManaXQuote.forCast(xSpell("Comet Storm", payer), payer));
    }

    @Test
    public void piracyLetsThePayerTapOtherPlayersLands() {
        final Game game = initAndCreateGame();
        final Player payer = game.getPhaseHandler().getPlayerTurn();
        addCards("Mountain", 4, payer);
        addCards("Island", 3, payer.getSingleOpponent());
        final SpellAbility storm = xSpell("Comet Storm", payer);
        assertEquals(new ManaXQuote(2, 0), ManaXQuote.forCast(storm, payer));

        AbilityUtils.resolve(putOnStack(addCardToZone("Piracy", payer, ZoneType.Hand), payer));
        game.getAction().checkStateEffects(false);
        assertTrue(payer.hasKeyword("Piracy"));
        assertEquals(new ManaXQuote(null, 0), ManaXQuote.forCast(storm, payer));
    }

    @Test
    public void anInertManaRuleDoesNotRevealHiddenCards() {
        final Game game = initAndCreateGame();
        final Player payer = game.getPhaseHandler().getPlayerTurn();
        final Player opponent = payer.getSingleOpponent();
        addCards("Mountain", 5, payer);
        final SpellAbility storm = xSpell("Comet Storm", payer);
        assertEquals(new ManaXQuote(3, 0), ManaXQuote.forCast(storm, payer));

        addCardToZone("Wild Growth", opponent, ZoneType.Hand);
        addCardToZone("Myr Superion", opponent, ZoneType.Hand);
        addCardToZone("Overgrowth", opponent, ZoneType.Graveyard);
        assertEquals(new ManaXQuote(3, 0), ManaXQuote.forCast(storm, payer));
    }

    @Test
    public void activeManaTriggersLeaveTheMaximumOpen() {
        final Game game = initAndCreateGame();
        final Player payer = game.getPhaseHandler().getPlayerTurn();
        addCards("Mountain", 4, payer);
        addCard("Mana Flare", payer.getSingleOpponent());
        assertEquals(new ManaXQuote(null, 0), ManaXQuote.forCast(xSpell("Comet Storm", payer), payer));
    }

    @Test
    public void convokeLeavesTheMaximumOpen() {
        final Game game = initAndCreateGame();
        final Player payer = game.getPhaseHandler().getPlayerTurn();
        addCards("Forest", 4, payer);
        addCard("Grizzly Bears", payer);
        assertEquals(new ManaXQuote(null, 0), ManaXQuote.forCast(xSpell("Chord of Calling", payer), payer));
    }

    @Test
    public void aNonmanaCostDoesNotHideTheGenericReduction() {
        final Game game = initAndCreateGame();
        final Player payer = game.getPhaseHandler().getPlayerTurn();
        addCards("Island", 2, payer);
        addCard("Sapphire Medallion", payer);
        assertEquals(new ManaXQuote(null, 1), ManaXQuote.forCast(xSpell("Reshape", payer), payer));
    }

    @Test
    public void usesEachFlexibleSourceOnceAndIncludesFloatingMana() {
        final Game game = initAndCreateGame();
        final Player payer = game.getPhaseHandler().getPlayerTurn();
        addCard("Steam Vents", payer);
        addCard("Sol Ring", payer);
        final SpellAbility storm = xSpell("Comet Storm", payer);
        assertNull(ManaXQuote.forCast(storm, payer).maximum());
        addCard("Darksteel Ingot", payer);
        addCard("Llanowar Elves", payer).setSickness(false);
        assertEquals(new ManaXQuote(3, 0), ManaXQuote.forCast(storm, payer));

        final Card mountain = addCard("Mountain", payer);
        final SpellAbility mana = mountain.getManaAbilities().get(0);
        mana.setActivatingPlayer(payer);
        assertTrue(ComputerUtil.playNoStack(payer, mana, game, false));
        assertTrue(mountain.isTapped());
        assertEquals(new ManaXQuote(4, 0), ManaXQuote.forCast(storm, payer));
        assertEquals(1, payer.getManaPool().totalMana());
    }

    @Test
    public void commanderTaxLeavesLessForX() {
        final Game game = initAndCreateGame();
        final Player payer = game.getPhaseHandler().getPlayerTurn();
        addCards("Forest", 4, payer);
        addCard("Island", payer);
        final Card commander = addCardToZone("The Goose Mother", payer, ZoneType.Command);
        payer.addCommander(commander);
        final SpellAbility cast = putOnStack(commander, payer);
        assertEquals(new ManaXQuote(3, 0), ManaXQuote.forCast(cast, payer));
        payer.incCommanderCast(commander);
        assertEquals(new ManaXQuote(1, 0), ManaXQuote.forCast(cast, payer));
    }

    @Test
    public void quotesThirtySourcesWithoutWalkingTheRangeOfX() {
        final Game game = initAndCreateGame();
        final Player payer = game.getPhaseHandler().getPlayerTurn();
        addCards("Mountain", 30, payer);
        final SpellAbility storm = xSpell("Comet Storm", payer);
        final long started = System.nanoTime();
        assertEquals(new ManaXQuote(28, 0), ManaXQuote.forCast(storm, payer));
        System.out.println("30 sources, one mana X quote: " + TimeUnit.NANOSECONDS.toMicros(System.nanoTime() - started) + " µs");
    }

    @Test
    public void doesNotCapTheQuoteAtNinetyNine() {
        final Game game = initAndCreateGame();
        final Player payer = game.getPhaseHandler().getPlayerTurn();
        addCard("Forest", payer);
        final List<Card> rocks = addCards("Sol Ring", 51, payer);
        assertEquals(new ManaXQuote(102, 0), ManaXQuote.forCast(xSpell("Mistcutter Hydra", payer), payer));
        assertFalse(rocks.stream().anyMatch(Card::isTapped));
    }

    @Test
    public void activationAllocatesOrdinaryManaAndArtifactTapsSeparately() {
        final Player payer = initAndCreateGame().getPhaseHandler().getPlayerTurn();
        final SpellAbility overlord = xActivation("Necron Overlord", payer);
        final Card swamp = addCard("Swamp", payer);
        final Card relic = addCard("Darksteel Relic", payer);
        final Card vault = addCard("Vault of Whispers", payer);
        assertEquals(new ManaXQuote(1, 0), ManaXQuote.forActivation(overlord, payer));
        addCard("Ornithopter", payer);
        assertEquals(new ManaXQuote(2, 0), ManaXQuote.forActivation(overlord, payer));
        assertFalse(vault.isTapped());
        assertFalse(relic.isTapped());
        assertFalse(swamp.isTapped());
        assertFalse(overlord.getHostCard().isTapped());
        assertNull(overlord.getXManaCostPaid());
        assertEquals(0, payer.getManaPool().totalMana());
    }

    @Test
    public void aZeroOnlyActivationStillHasAKnownBound() {
        final Player payer = initAndCreateGame().getPhaseHandler().getPlayerTurn();
        final SpellAbility overlord = xActivation("Necron Overlord", payer);
        addCard("Vault of Whispers", payer);
        assertEquals(new ManaXQuote(0, 0), ManaXQuote.forActivation(overlord, payer));
    }

    @Test
    public void activationUsesTheReductionWithoutIgnoringItsFloor() {
        final Player payer = initAndCreateGame().getPhaseHandler().getPlayerTurn();
        final SpellAbility overlord = xActivation("Necron Overlord", payer);
        addCards("Darksteel Relic", 4, payer);
        addCard("Training Grounds", payer);
        assertEquals(new ManaXQuote(0, null), ManaXQuote.forActivation(overlord, payer));
        addCard("Swamp", payer);
        assertEquals(new ManaXQuote(3, null), ManaXQuote.forActivation(overlord, payer));
    }

    @Test
    public void sourceTapIsReservedForAnActivationWithTwoXShards() {
        final Player payer = initAndCreateGame().getPhaseHandler().getPlayerTurn();
        final SpellAbility vault = xActivation("Treasure Vault", payer);
        addCards("Swamp", 3, payer);
        assertEquals(new ManaXQuote(1, 0), ManaXQuote.forActivation(vault, payer));
    }

    @Test
    public void hybridActivationWithSeparateSacrifice() {
        final Player payer = initAndCreateGame().getPhaseHandler().getPlayerTurn();
        final SpellAbility artisan = xActivation("Fiend Artisan", payer);
        addCard("Grizzly Bears", payer);
        addCard("Swamp", payer);
        addCard("Forest", payer);
        assertEquals(new ManaXQuote(1, 0), ManaXQuote.forActivation(artisan, payer));
        addCard("Dryad Arbor", payer).setSickness(false);
        assertNull(ManaXQuote.forActivation(artisan, payer).maximum());
    }

    @Test
    public void restrictedManaSourceLeavesAnActivationQuoteOpen() {
        final Player payer = initAndCreateGame().getPhaseHandler().getPlayerTurn();
        final SpellAbility basket = xActivation("Snake Basket", payer);
        addCard("Swamp", payer);
        assertEquals(new ManaXQuote(1, 0), ManaXQuote.forActivation(basket, payer));
        addCard("Mishra's Workshop", payer);
        assertNull(ManaXQuote.forActivation(basket, payer).maximum());
    }

    @Test
    public void tappingTheHostDoesNotRuleOutItsNontapManaAbility() {
        final Game game = initAndCreateGame();
        final Player payer = game.getPhaseHandler().getPlayerTurn();
        addCardToZone("Oracle of Nectars", payer, ZoneType.Graveyard);
        addCardToZone("Crystalline Crawler", payer, ZoneType.Graveyard);
        final Card ooze = addCard("Necrotic Ooze", payer);
        ooze.setSickness(false);
        ooze.setCounters(CounterEnumType.P1P1, 1);
        addCard("Swamp", payer);
        game.getAction().checkStaticAbilities();
        assertTrue(ooze.getManaAbilities().anyMatch(ma -> !ma.getPayCosts().hasTapCost()));
        assertNull(ManaXQuote.forActivation(xActivation(ooze, payer), payer).maximum());
    }

    @Test
    public void aDiscountThatStartsAfterTheSourceTapsLeavesTheQuoteOpen() {
        final Player payer = initAndCreateGame().getPhaseHandler().getPlayerTurn();
        final SpellAbility oracle = xActivation("Oracle of Nectars", payer);
        addCard("Swamp", payer);
        assertEquals(new ManaXQuote(1, 0), ManaXQuote.forActivation(oracle, payer));
        oracle.getHostCard().addStaticAbility("Mode$ ReduceCost | Type$ Ability | ValidCard$ Card.Self"
                + " | Amount$ 1 | IsPresent$ Card.Self+tapped");
        assertNull(ManaXQuote.forActivation(oracle, payer).maximum());
    }

    private SpellAbility xActivation(final String name, final Player payer) {
        final Card source = addCard(name, payer);
        source.setSickness(false);
        return xActivation(source, payer);
    }

    private SpellAbility xActivation(final Card source, final Player payer) {
        final SpellAbility ability = source.getSpellAbilities().stream()
                .filter(sa -> sa.isActivatedAbility() && sa.costHasManaX()).findFirst().orElseThrow();
        ability.setActivatingPlayer(payer);
        return ability;
    }

    private SpellAbility xSpell(final String name, final Player payer) {
        return putOnStack(addCardToZone(name, payer, ZoneType.Hand), payer);
    }

    private static SpellAbility putOnStack(final Card card, final Player payer) {
        final SpellAbility spell = card.getFirstSpellAbility();
        spell.setActivatingPlayer(payer);
        spell.setHostCard(payer.getGame().getAction().moveToStack(card, spell));
        return spell;
    }
}
