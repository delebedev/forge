package forge.ai.ability;

import java.util.ArrayList;
import java.util.List;

import org.testng.AssertJUnit;
import org.testng.annotations.Test;

import forge.ai.AITest;
import forge.ai.SpellAbilityAi;
import forge.ai.SpellApiToAi;
import forge.game.Game;
import forge.game.GameEntity;
import forge.game.ability.AbilityFactory;
import forge.game.ability.ApiType;
import forge.game.ability.effects.PlayEffect;
import forge.game.card.Card;
import forge.game.card.CounterEnumType;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.trigger.TriggerType;
import forge.game.zone.ZoneType;

public class DamageDealAiTest extends AITest {
    @Test(timeOut = 5000)
    public void suspendedDamageCanTargetAnIndestructibleAndItsController() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(1);
        addCard("Leyline of Sanctity", game.getPlayers().get(0));
        final Card myr = addCard("Darksteel Myr", ai);
        final Card reprisal = addCardToZone("Furious Reprisal", ai, ZoneType.Exile);
        reprisal.addChangedCardKeywords(List.of("Suspend"), List.of(), false, game.getNextTimestamp(), null);
        game.getAction().checkStateEffects(true);
        final SpellAbility freeCast = reprisal.getTriggers().stream()
                .filter(t -> t.getMode() == TriggerType.CounterRemoved)
                .findFirst().orElseThrow().ensureAbility();
        freeCast.setActivatingPlayer(ai);

        new PlayEffect().resolve(freeCast);

        final SpellAbility cast = game.getStack().peekAbility();
        AssertJUnit.assertNotNull(cast);
        AssertJUnit.assertEquals("Furious Reprisal", cast.getHostCard().getName());
        AssertJUnit.assertEquals(List.of(myr, ai), new ArrayList<>(cast.getTargets()));
    }

    @Test(timeOut = 5000)
    public void mandatoryDamageStopsAfterTwoOwnPlaneswalkers() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(1);
        final Card jace = addCard("Jace Beleren", ai);
        final Card nissa = addCard("Nissa Revane", ai);
        jace.setCounters(CounterEnumType.LOYALTY, 3);
        nissa.setCounters(CounterEnumType.LOYALTY, 3);
        final SpellAbility effect = AbilityFactory.getAbility(
                "DB$ DealDamage | ValidTgts$ Planeswalker | TargetMin$ 2 | TargetMax$ 3 | NumDmg$ 1", jace);
        effect.setActivatingPlayer(ai);

        AssertJUnit.assertTrue(new DamageDealAi().doTrigger(ai, effect, true));

        AssertJUnit.assertEquals(List.of(jace, nissa), new ArrayList<>(effect.getTargets()));
        AssertJUnit.assertTrue(effect.isTargetNumberValid());
    }

    @Test
    public void upToTwoDamageTargetsCanStillChooseZero() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(1);
        addCard("Absolute Law", ai);
        final Card kujata = addCard("Summon: Kujata", ai);
        game.getAction().checkStateEffects(true);
        final SpellAbility chapter = kujata.getTriggers().stream()
                .map(t -> t.ensureAbility()).filter(sa -> sa.getApi() == ApiType.DealDamage)
                .findFirst().orElseThrow();
        chapter.setActivatingPlayer(ai);
        AssertJUnit.assertFalse(chapter.canTarget(kujata));

        AssertJUnit.assertTrue(new DamageDealAi().doTrigger(ai, chapter, true));

        AssertJUnit.assertTrue(chapter.isTargetNumberValid());
        AssertJUnit.assertTrue(chapter.getTargets().isEmpty());
    }

    @Test
    public void dividedDamageStillKeepsItsDistinctTargetsAndShares() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(1);
        final Player opponent = game.getPlayers().get(0);
        addCard("Leyline of Sanctity", opponent);
        final Card bear = addCard("Grizzly Bears", opponent);
        final Card elf = addCard("Llanowar Elves", opponent);
        game.getAction().checkStateEffects(true);
        final SpellAbility arc = addCardToZone("Arc Lightning", ai, ZoneType.Hand).getFirstSpellAbility();
        arc.setActivatingPlayer(ai);

        AssertJUnit.assertTrue(new DamageDealAi().doTriggerNoCostWithSubs(ai, arc, true).willingToPlay());

        AssertJUnit.assertTrue(arc.isTargetNumberValid());
        AssertJUnit.assertEquals(2, arc.getTargets().size());
        AssertJUnit.assertEquals(Integer.valueOf(2), arc.getDividedValue(bear));
        AssertJUnit.assertEquals(Integer.valueOf(1), arc.getDividedValue(elf));
    }

    @Test
    public void testChooseSingleEntityPrefersOpponentPlayer() {
        // Test for Comet, Stellar Pup fix: AI should target opponent player
        // instead of its own creatures when dealing damage
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);
        Player opponent = game.getPlayers().get(0);

        // Setup: AI has a creature, opponent has none
        Card aiCreature = addCard("Elvish Mystic", ai);

        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        game.getAction().checkStateEffects(true);

        // Create a mock SpellAbility for damage dealing
        Card dummySource = addCard("Mountain", ai);
        SpellAbility damageSa = new SpellAbility.EmptySa(ApiType.DealDamage, dummySource, ai);
        damageSa.putParam("NumDmg", "5");

        // Create options: opponent player + AI's creature
        List<GameEntity> options = new ArrayList<>();
        options.add(opponent);
        options.add(aiCreature);

        // Get the DamageDealAi and test chooseSingleEntity
        SpellAbilityAi damageAi = SpellApiToAi.Converter.get(ApiType.DealDamage);
        GameEntity chosen = damageAi.chooseSingleEntity(ai, damageSa, options, false, null, null);

        // AI should choose opponent player, not its own creature
        AssertJUnit.assertEquals("AI should target opponent player when dealing damage", opponent, chosen);
    }

    @Test
    public void testChooseSingleEntityPrefersKillableOpponentCreature() {
        // When opponent has creatures, AI should prefer killing the one it can kill
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);
        Player opponent = game.getPlayers().get(0);

        // Setup: Opponent has two creatures - one killable (2 toughness), one not (3 toughness)
        Card killableCreature = addCard("Grizzly Bears", opponent);  // 2/2
        Card toughCreature = addCard("Centaur Courser", opponent);   // 3/3

        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        game.getAction().checkStateEffects(true);

        // Create a mock SpellAbility for damage dealing (enough to kill the 2/2 but not the 3/3)
        Card dummySource = addCard("Mountain", ai);
        SpellAbility damageSa = new SpellAbility.EmptySa(ApiType.DealDamage, dummySource, ai);
        damageSa.putParam("NumDmg", "2");

        // Create options: both creatures (tough one first to ensure AI picks correctly)
        List<GameEntity> options = new ArrayList<>();
        options.add(toughCreature);
        options.add(killableCreature);

        // Get the DamageDealAi and test chooseSingleEntity
        SpellAbilityAi damageAi = SpellApiToAi.Converter.get(ApiType.DealDamage);
        GameEntity chosen = damageAi.chooseSingleEntity(ai, damageSa, options, false, null, null);

        // AI should choose the creature it can kill (Grizzly Bears)
        AssertJUnit.assertEquals("AI should target opponent creature it can kill", killableCreature, chosen);
    }

    private boolean shouldTargetPlayerWithProwess(final String cardName, final boolean useDamageSubAbility) {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(1);
        addCard("Monastery Swiftspear", ai);
        final Card burn = addCardToZone(cardName, ai, ZoneType.Hand);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);

        final SpellAbility root = burn.getFirstSpellAbility();
        root.setActivatingPlayer(ai);
        final SpellAbility damage = useDamageSubAbility ? root.getSubAbility() : root;
        if (damage == null) {
            throw new AssertionError(cardName + " has no damage sub-ability");
        }
        damage.setActivatingPlayer(ai);
        final DamageDealAi damageAi = (DamageDealAi) SpellApiToAi.Converter.get(ApiType.DealDamage);
        return damageAi.shouldTgtP(ai, damage, 3, false);
    }

    @Test
    public void testLavaSpikeCanTargetPlayerBeforeCombatForProwess() {
        AssertJUnit.assertTrue("Lava Spike should be allowed to target the player to trigger Prowess before combat",
                shouldTargetPlayerWithProwess("Lava Spike", false));
    }

    @Test
    public void testSkullcrackDamageSubAbilityUsesRootSpellForProwess() {
        AssertJUnit.assertTrue("Skullcrack's nested damage ability should be allowed to target the player before combat",
                shouldTargetPlayerWithProwess("Skullcrack", true));
    }

    @Test
    public void testChooseSingleEntityMandatoryTargetsOwnWorst() {
        // When mandatory and only own stuff available, target worst creature
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);

        // Setup: AI has two creatures of different value
        Card weakCreature = addCard("Elvish Mystic", ai);  // 1/1
        Card strongCreature = addCard("Serra Angel", ai);  // 4/4 flying vigilance

        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        game.getAction().checkStateEffects(true);

        // Create a mock SpellAbility for damage dealing
        Card dummySource = addCard("Mountain", ai);
        SpellAbility damageSa = new SpellAbility.EmptySa(ApiType.DealDamage, dummySource, ai);
        damageSa.putParam("NumDmg", "2");

        // Create options: only AI's creatures (mandatory, no opponents)
        List<GameEntity> options = new ArrayList<>();
        options.add(weakCreature);
        options.add(strongCreature);

        // Get the DamageDealAi and test chooseSingleEntity (not optional = mandatory)
        SpellAbilityAi damageAi = SpellApiToAi.Converter.get(ApiType.DealDamage);
        GameEntity chosen = damageAi.chooseSingleEntity(ai, damageSa, options, false, null, null);

        // AI should choose its worst creature (Elvish Mystic)
        AssertJUnit.assertEquals("AI should target its worst creature when mandatory", weakCreature, chosen);
    }

    @Test
    public void testChooseSingleEntityMandatoryPrefersTeammateOverOwn() {
        // When mandatory, AI should target teammate's creature before its own
        Game game = initAndCreateThreePlayerGame();
        Player ai = game.getPlayers().get(1);
        Player ally = game.getPlayers().get(2);
        Player opponent = game.getPlayers().get(0);

        // Set up teams: AI and ally on team 0, opponent on team 1
        ai.setTeam(0);
        ally.setTeam(0);
        opponent.setTeam(1);

        // Setup: AI and ally both have creatures
        Card aiCreature = addCard("Serra Angel", ai);      // 4/4 - stronger
        Card allyCreature = addCard("Elvish Mystic", ally); // 1/1 - weaker

        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        game.getAction().checkStateEffects(true);

        // Create a mock SpellAbility for damage dealing
        Card dummySource = addCard("Mountain", ai);
        SpellAbility damageSa = new SpellAbility.EmptySa(ApiType.DealDamage, dummySource, ai);
        damageSa.putParam("NumDmg", "2");

        // Create options: only AI's and ally's creatures (no opponent targets - mandatory scenario)
        List<GameEntity> options = new ArrayList<>();
        options.add(aiCreature);
        options.add(allyCreature);

        // Get the DamageDealAi and test chooseSingleEntity
        SpellAbilityAi damageAi = SpellApiToAi.Converter.get(ApiType.DealDamage);
        GameEntity chosen = damageAi.chooseSingleEntity(ai, damageSa, options, false, null, null);

        // AI should choose ally's worst creature before its own
        AssertJUnit.assertEquals("AI should target ally's creature before its own when mandatory", allyCreature, chosen);
    }
}
