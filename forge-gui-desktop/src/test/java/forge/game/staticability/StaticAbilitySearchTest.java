package forge.game.staticability;

import java.util.AbstractSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.testng.AssertJUnit;
import org.testng.annotations.Test;

import forge.ai.AITest;
import forge.ai.ComputerUtilAbility;
import forge.card.CardStateName;
import forge.card.mana.ManaCost;
import forge.game.Game;
import forge.game.GameActionUtil;
import forge.game.card.Card;
import forge.game.card.CardCollection;
import forge.game.card.CardCollectionView;
import forge.game.card.CardCopyService;
import forge.game.card.CardLists;
import forge.game.card.CardState;
import forge.game.cost.CostAdjustment;
import forge.game.mana.ManaCostBeingPaid;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

/**
 * Rules questions such as "can this be targeted?" look for static abilities of one mode on the whole board. They must
 * not read every other ability there each time, and must still notice each change at once.
 */
public class StaticAbilitySearchTest extends AITest {
    private static final int CREATURES = 40;

    /** An ability's modes, counting each time one is looked up. */
    private static final class CountingModes extends AbstractSet<StaticAbilityMode> {
        private final Set<StaticAbilityMode> modes;
        private final AtomicInteger lookups;

        CountingModes(final Set<StaticAbilityMode> modes, final AtomicInteger lookups) {
            this.modes = modes;
            this.lookups = lookups;
        }

        @Override
        public boolean contains(final Object mode) {
            lookups.incrementAndGet();
            return modes.contains(mode);
        }

        @Override
        public Iterator<StaticAbilityMode> iterator() {
            return modes.iterator();
        }

        @Override
        public int size() {
            return modes.size();
        }
    }

    @Test
    public void questionsDoNotReadAbilitiesOfOtherModes() {
        final Game game = initAndCreateGame();
        final Player p = game.getPlayers().get(1);
        final AtomicInteger lookups = new AtomicInteger();
        for (int i = 0; i < CREATURES; i++) {
            final StaticAbility other = addCard("Grizzly Bears", p).addStaticAbility(
                    "Mode$ CantSacrifice | ValidCard$ Card.Self | Description$ CARDNAME can't be sacrificed.");
            other.setMode(new CountingModes(other.getMode(), lookups));
        }
        final Card bears = addCard("Grizzly Bears", p);
        final Card bolt = addCardToZone("Lightning Bolt", p, ZoneType.Hand);
        final SpellAbility cast = bolt.getFirstSpellAbility();
        cast.setActivatingPlayer(p);

        assertReadsNone(lookups, "ways to cast", () -> GameActionUtil.getAlternativeCosts(cast, p, false));
        assertReadsNone(lookups, "can be targeted", () -> StaticAbilityCantTarget.cantTarget(bears, cast));
        assertReadsNone(lookups, "flash", () -> StaticAbilityCastWithFlash.anyWithFlash(cast, bolt, p));
        assertReadsNone(lookups, "flash after choices", () -> StaticAbilityCastWithFlash.anyWithFlashNeedsInfo(cast, bolt, p));
        assertReadsNone(lookups, "turn order", () -> StaticAbilityTurnPhaseReversed.isTurnReversed(p));
        assertReadsNone(lookups, "can be cast", () -> StaticAbilityCantBeCast.cantBeCastAbility(cast, bolt, p));
        assertReadsNone(lookups, "can be activated", () -> StaticAbilityCantBeCast.cantBeActivatedAbility(cast, bolt, p));
        assertReadsNone(lookups, "land can be played", () -> StaticAbilityCantBeCast.cantPlayLandAbility(cast, bolt, p));
        assertReadsNone(lookups, "devotion", () -> StaticAbilityDevotion.getDevotionMod(p));
        assertReadsNone(lookups, "colorless source", () -> StaticAbilityColorlessDamageSource.colorlessDamageSource(bears.getCurrentState()));
        assertReadsNone(lookups, "effects on spells", () -> game.getAction().hasStaticAbilityAffectingZone(ZoneType.Stack, null));
    }

    private static void assertReadsNone(final AtomicInteger lookups, final String question, final Runnable ask) {
        lookups.set(0);
        ask.run();
        AssertJUnit.assertEquals(question + ": abilities of another mode read", 0, lookups.get());
    }

    @Test
    public void anAbilityGainedOrLostWithoutAnEventIsSeenAtOnce() {
        final Game game = initAndCreateGame();
        final Player p = game.getPlayers().get(1);
        final Card bears = addCard("Grizzly Bears", p);
        final SpellAbility bolt = addCardToZone("Lightning Bolt", p, ZoneType.Hand).getFirstSpellAbility();
        bolt.setActivatingPlayer(p);

        AssertJUnit.assertNull(StaticAbilityCantTarget.cantTarget(bears, bolt));
        final StaticAbility cantTarget = bears.addStaticAbility(
                "Mode$ CantTarget | ValidTarget$ Card.Self | Description$ CARDNAME can't be the target of spells or abilities.");
        AssertJUnit.assertSame(cantTarget, StaticAbilityCantTarget.cantTarget(bears, bolt));
        bears.getCurrentState().removeStaticAbility(cantTarget);
        AssertJUnit.assertNull(StaticAbilityCantTarget.cantTarget(bears, bolt));

        final long shroud = game.getNextTimestamp();
        bears.addChangedCardKeywords(List.of("Shroud"), null, false, shroud, null);
        AssertJUnit.assertNotNull(StaticAbilityCantTarget.cantTarget(bears, bolt));
        bears.removeChangedCardKeywords(shroud, 0L);
        AssertJUnit.assertNull(StaticAbilityCantTarget.cantTarget(bears, bolt));
    }

    @Test
    public void aStaticCheckLeavesNoHalfwayAnswers() {
        final Game game = initAndCreateGame();
        final Player p = game.getPlayers().get(1);
        addCard("Heliod, Sun-Crowned", p); // asks for devotion in the type layer, before abilities are granted
        final Card bears = addCard("Grizzly Bears", p);
        bears.setSVar("MoreDevotion", "Mode$ Devotion | ValidPlayer$ You | Value$ 1 | Description$ Your devotion is increased by one.");
        bears.addStaticAbility("Mode$ Continuous | Affected$ Card.Self | AddStaticAbility$ MoreDevotion | Description$ Grants it.");

        game.getReplacementHandler().withStableCantHappenChecks(() -> {
            game.getAction().checkStaticAbilities(false);
            AssertJUnit.assertEquals(1, StaticAbilityDevotion.getDevotionMod(p));
            return null;
        });
    }

    @Test
    public void aCopyStandsInForItsCard() {
        final Game game = initAndCreateGame();
        final Player p = game.getPlayers().get(1);
        final Card bears = addCard("Grizzly Bears", p);
        bears.addStaticAbility("Mode$ AlternativeCost | ValidSA$ Spell.Self | EffectZone$ All | Cost$ 0 | Description$ Free.");
        final Card copy = CardCopyService.getLKICopy(bears);

        final SpellAbility cast = copy.getFirstSpellAbility();
        AssertJUnit.assertEquals("the ability of the card and of its copy count once", 1,
                StaticAbilityAlternativeCost.alternativeCosts(cast, copy, p).size());
    }

    /** A creature that tells when its static abilities are looked at. */
    private static final class WatchedCard extends Card {
        private final Runnable onLook;

        WatchedCard(final Player p, final Runnable onLook) {
            super(p.getGame().nextCardId(), p.getGame());
            this.onLook = onLook;
            setName("Watched Bear");
            addType("Creature");
            setOwner(p);
            setGameTimestamp(p.getGame().getNextTimestamp());
            p.getZone(ZoneType.Battlefield).add(this);
        }

        @Override
        public boolean hasRemoveIntrinsic() {
            if (onLook != null) {
                onLook.run();
            }
            return super.hasRemoveIntrinsic();
        }
    }

    @Test
    public void legalTargetsSearchTheBoardOnce() {
        final Game game = initAndCreateGame();
        final Player p = game.getPlayers().get(1);
        final AtomicInteger looks = new AtomicInteger();
        final CardCollectionView board = addCountingCreatures(p, looks);
        final SpellAbility bolt = addCardToZone("Lightning Bolt", p, ZoneType.Hand).getFirstSpellAbility();
        bolt.setActivatingPlayer(p);

        looks.set(0);
        AssertJUnit.assertEquals(CREATURES, CardLists.getTargetableCards(board, bolt).size());
        assertLooksPerCreature(looks, 10);

        looks.set(0);
        AssertJUnit.assertEquals(CREATURES + game.getPlayers().size(), bolt.getTargetRestrictions().getAllCandidates(bolt).size());
        assertLooksPerCreature(looks, 10);

        final SpellAbility murder = addCardToZone("Murder", p, ZoneType.Hand).getFirstSpellAbility();
        murder.setActivatingPlayer(p);
        murder.getTargets().addAll(board); // so the search goes on to the last creature
        looks.set(0);
        AssertJUnit.assertFalse(murder.getTargetRestrictions().hasCandidates(murder));
        assertLooksPerCreature(looks, 10);
    }

    @Test
    public void playableAbilitiesShareTheirSearches() {
        final Game game = initAndCreateGame();
        final Player p = game.getPlayers().get(1);
        final AtomicInteger looks = new AtomicInteger();
        addCountingCreatures(p, looks);
        final CardCollection hand = new CardCollection();
        for (int i = 0; i < CREATURES; i++) {
            hand.add(addCardToZone("Grizzly Bears", p, ZoneType.Hand));
        }

        looks.set(0);
        AssertJUnit.assertEquals(CREATURES, ComputerUtilAbility.getSpellAbilities(hand, p).size());
        // the cost of each spell still takes a search of its own
        assertLooksPerCreature(looks, CREATURES + 10);
    }

    @Test
    public void anAbilityLostWhileBrieflyFaceDownIsFoundAfterwards() {
        assertSearchedForAnew(CardStateName.Original, 1, 0);
    }

    @Test
    public void anAbilityGainedWhileBrieflyFaceDownIsFoundMeanwhile() {
        assertSearchedForAnew(CardStateName.FaceDown, 0, 1);
    }

    /** Gives one side of a morph card more devotion and asks for it while each check turns the card face down. */
    private void assertSearchedForAnew(final CardStateName side, final int faceUp, final int faceDown) {
        final Game game = initAndCreateGame();
        final Player p = game.getPlayers().get(1);
        final Card morph = addCardToZone("Battering Craghorn", p, ZoneType.Hand);
        final SpellAbility cast = morph.getAllPossibleAbilities(p, false).stream()
                .filter(SpellAbility::isCastFaceDown).findFirst().orElseThrow();
        AssertJUnit.assertSame(morph, cast.getHostCard());
        final CardState state = morph.getState(side);
        state.addStaticAbility(StaticAbility.create(
                "Mode$ Devotion | EffectZone$ All | ValidPlayer$ You | Value$ 1 | Description$ Your devotion is increased by one.",
                morph, state, true));
        p.getZone(ZoneType.Hand).remove(morph);
        p.getZone(ZoneType.Exile).add(morph);
        cast.getRestrictions().setZone(ZoneType.Exile);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, p);
        AssertJUnit.assertTrue(cast.canPlay());

        final AtomicInteger asked = new AtomicInteger();
        final AtomicBoolean asking = new AtomicBoolean();
        new WatchedCard(p, () -> {
            if (morph.isFaceDown() && asking.compareAndSet(false, true)) {
                asked.incrementAndGet();
                AssertJUnit.assertEquals("while face down", faceDown, StaticAbilityDevotion.getDevotionMod(p));
                asking.set(false);
            }
        });
        final Map<String, Runnable> checks = Map.of(
                "cost", () -> CostAdjustment.adjust(cast.getPayCosts(), cast, false),
                "mana cost", () -> CostAdjustment.adjust(new ManaCostBeingPaid(ManaCost.get(3)), cast, p, null, true, false),
                "can be cast", cast::canPlay);
        checks.forEach((name, check) -> game.getReplacementHandler().withStableCantHappenChecks(() -> {
            asked.set(0);
            AssertJUnit.assertEquals(name + ": before", faceUp, StaticAbilityDevotion.getDevotionMod(p));
            check.run();
            AssertJUnit.assertTrue(name + ": asked while face down", asked.get() > 0);
            AssertJUnit.assertEquals(name + ": after", faceUp, StaticAbilityDevotion.getDevotionMod(p));
            return null;
        }));
    }

    private static CardCollectionView addCountingCreatures(final Player p, final AtomicInteger looks) {
        for (int i = 0; i < CREATURES; i++) {
            new WatchedCard(p, looks::incrementAndGet);
        }
        return p.getCardsIn(ZoneType.Battlefield);
    }

    private static void assertLooksPerCreature(final AtomicInteger looks, final int most) {
        final int perCreature = looks.get() / CREATURES;
        AssertJUnit.assertTrue("each creature looked at " + perCreature + " times", perCreature <= most);
    }
}
