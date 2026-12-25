package forge.game.replacement;

import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import org.testng.AssertJUnit;
import org.testng.annotations.Test;

import forge.ai.AITest;
import forge.ai.ComputerUtilCombat;
import forge.ai.ComputerUtilMana;
import forge.card.CardType;
import forge.game.ability.AbilityFactory;
import forge.game.ability.AbilityKey;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.card.CardCopyService;
import forge.game.combat.Combat;
import forge.game.combat.CombatUtil;
import forge.game.event.GameEventTurnEnded;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.staticability.StaticAbilityCantAttackBlock;
import forge.game.trigger.TriggerHandler;
import forge.game.zone.ZoneType;

/**
 * Inside ReplacementHandler.withStableCantHappenChecks the searches for replacement effects, static abilities, triggers,
 * keyword pumps and mana sources, and the Tap and Untap "can't happen" verdicts, are remembered while the game does not
 * change. Each test changes the game silently (adding an effect directly, without an event) to tell a remembered answer
 * from a fresh one, then checks which kinds of change make the handler ask again.
 */
public class StableCantHappenChecksTest extends AITest {

    private static void addCantTap(Card host) {
        host.addReplacementEffect(ReplacementHandler.parseReplacement(
                "Event$ Tap | ActiveZones$ Battlefield | ValidCard$ Creature | Layer$ CantHappen | Description$ Creatures can't become tapped.",
                host, true));
    }

    @Test
    public void aVerdictIsRememberedUntilAGameEvent() {
        Game game = initAndCreateGame();
        Player p = game.getPlayers().get(1);
        Card bears = addCard("Grizzly Bears", p);
        Card host = addCard("Ornithopter", p);
        ReplacementHandler handler = game.getReplacementHandler();

        handler.withStableCantHappenChecks(() -> {
            AssertJUnit.assertTrue(bears.canTap());
            addCantTap(host);
            AssertJUnit.assertTrue("remembered while nothing happened", bears.canTap());
            game.fireEvent(new GameEventTurnEnded());
            AssertJUnit.assertFalse("a game event forgets", bears.canTap());
            return null;
        });
        AssertJUnit.assertFalse(bears.canTap());
    }

    @Test
    public void aStaticAbilityCheckForgets() {
        Game game = initAndCreateGame();
        Player p = game.getPlayers().get(1);
        Card bears = addCard("Grizzly Bears", p);
        Card host = addCard("Ornithopter", p);

        game.getReplacementHandler().withStableCantHappenChecks(() -> {
            AssertJUnit.assertTrue(bears.canTap());
            addCantTap(host);
            game.getAction().checkStaticAbilities();
            AssertJUnit.assertFalse(bears.canTap());
            return null;
        });
    }

    @Test
    public void eachScopeStartsWithNothingRemembered() {
        Game game = initAndCreateGame();
        Player p = game.getPlayers().get(1);
        Card bears = addCard("Grizzly Bears", p);
        Card host = addCard("Ornithopter", p);
        ReplacementHandler handler = game.getReplacementHandler();

        AssertJUnit.assertTrue(handler.withStableCantHappenChecks(bears::canTap));
        addCantTap(host);
        AssertJUnit.assertFalse(handler.withStableCantHappenChecks(bears::canTap));
    }

    @Test
    public void onlyTheScopeThreadUsesRememberedVerdicts() throws Exception {
        Game game = initAndCreateGame();
        Player p = game.getPlayers().get(1);
        Card bears = addCard("Grizzly Bears", p);
        Card host = addCard("Ornithopter", p);
        ReplacementHandler handler = game.getReplacementHandler();
        AtomicBoolean otherThreadCanTap = new AtomicBoolean(true);

        handler.withStableCantHappenChecks(() -> {
            AssertJUnit.assertTrue(bears.canTap());
            addCantTap(host);
            // a nested scope keeps the outer one's verdicts
            AssertJUnit.assertTrue(handler.withStableCantHappenChecks(bears::canTap));
            Thread other = new Thread(() -> otherThreadCanTap.set(bears.canTap()));
            other.start();
            try {
                other.join();
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
            return null;
        });
        AssertJUnit.assertFalse("another thread asks fresh", otherThreadCanTap.get());
    }

    @Test
    public void asIfHasteAbilitiesAreCollectedAgainAfterAChange() {
        Game game = initAndCreateGame();
        Player p = game.getPlayers().get(1);
        Card elf = addCard("Llanowar Elves", p);
        elf.setSickness(true);

        game.getReplacementHandler().withStableCantHappenChecks(() -> {
            AssertJUnit.assertTrue(elf.isAbilitySick());
            addCard("Thousand-Year Elixir", p);
            game.getAction().checkStaticAbilities();
            AssertJUnit.assertFalse(elf.isAbilitySick());
            return null;
        });
    }

    @Test
    public void aReplacementRunForgets() {
        Game game = initAndCreateGame();
        Player p = game.getPlayers().get(1);
        Card bears = addCard("Grizzly Bears", p);
        Card host = addCard("Ornithopter", p);
        ReplacementHandler handler = game.getReplacementHandler();

        handler.withStableCantHappenChecks(() -> {
            AssertJUnit.assertTrue(bears.canTap());
            addCantTap(host);
            AssertJUnit.assertTrue(bears.canTap());
            handler.run(ReplacementType.Untap, AbilityKey.mapFromAffected(host));
            AssertJUnit.assertFalse(bears.canTap());
            return null;
        });
    }

    @Test
    public void manaSourcesAreRememberedUntilTheGameChanges() {
        Game game = initAndCreateGame();
        Player p = game.getPlayers().get(1);
        Card forest = addCard("Forest", p);
        Card relic = addCard("Darksteel Relic", p);

        game.getReplacementHandler().withStableCantHappenChecks(() -> {
            AssertJUnit.assertEquals(1, ComputerUtilMana.getAvailableManaSources(p, true).size());
            relic.addSpellAbility(AbilityFactory.getAbility("AB$ Mana | Cost$ T | Produced$ C", relic));
            AssertJUnit.assertEquals("remembered while nothing happened", 1, ComputerUtilMana.getAvailableManaSources(p, true).size());
            game.fireEvent(new GameEventTurnEnded());
            AssertJUnit.assertEquals(2, ComputerUtilMana.getAvailableManaSources(p, true).size());

            // a probe taps a source and restores it without an event
            forest.setTapped(true);
            AssertJUnit.assertEquals(1, ComputerUtilMana.getAvailableManaSources(p, true).size());
            forest.setTapped(false);
            AssertJUnit.assertEquals(2, ComputerUtilMana.getAvailableManaSources(p, true).size());

            // a cost adjustment marks a source used to pay and a payment clears it, without an event
            forest.setUsedToPay(true);
            AssertJUnit.assertEquals(1, ComputerUtilMana.getAvailableManaSources(p, true).size());
            forest.setUsedToPay(false);
            AssertJUnit.assertEquals(2, ComputerUtilMana.getAvailableManaSources(p, true).size());
            return null;
        });
    }

    @Test
    public void damagePreventionIsSearchedAgainAfterAChange() {
        Game game = initAndCreateGame();
        Player p = game.getPlayers().get(1);
        Card bears = addCard("Grizzly Bears", p);
        Card host = addCard("Ornithopter", p);

        game.getReplacementHandler().withStableCantHappenChecks(() -> {
            AssertJUnit.assertEquals(2, p.staticDamagePrevention(2, 0, bears, true));
            host.addReplacementEffect(ReplacementHandler.parseReplacement(
                    "Event$ DamageDone | ActiveZones$ Battlefield | ValidTarget$ Player | Prevent$ True | Description$ Prevent all damage to players.",
                    host, true));
            AssertJUnit.assertEquals("remembered while nothing happened", 2, p.staticDamagePrevention(2, 0, bears, true));
            game.fireEvent(new GameEventTurnEnded());
            AssertJUnit.assertEquals(0, p.staticDamagePrevention(2, 0, bears, true));
            return null;
        });
        AssertJUnit.assertEquals(0, p.staticDamagePrevention(2, 0, bears, true));
    }

    @Test
    public void combatRestrictionsAreSearchedAgainAfterAChange() {
        Game game = initAndCreateGame();
        Player p = game.getPlayers().get(1);
        Card bears = addCard("Grizzly Bears", p);
        Card host = addCard("Ornithopter", p);

        game.getReplacementHandler().withStableCantHappenChecks(() -> {
            AssertJUnit.assertTrue(CombatUtil.canBlock(bears));
            host.addStaticAbility("Mode$ CantBlock | ValidCard$ Creature | Description$ Creatures can't block.");
            AssertJUnit.assertTrue("remembered while nothing happened", CombatUtil.canBlock(bears));
            game.getAction().checkStaticAbilities();
            AssertJUnit.assertFalse(CombatUtil.canBlock(bears));
            return null;
        });
        AssertJUnit.assertFalse(CombatUtil.canBlock(bears));
    }

    @Test
    public void whetherAStaticAbilityAppliesIsAskedEveryTime() {
        Game game = initAndCreateGame();
        Player p = game.getPlayers().get(1);
        Card bears = addCard("Grizzly Bears", p);
        Card host = addCard("Ornithopter", p);
        host.addStaticAbility("Mode$ CantBlock | ValidCard$ Creature.powerGE3 | Description$ Creatures with power 3 or greater can't block.");

        game.getReplacementHandler().withStableCantHappenChecks(() -> {
            AssertJUnit.assertTrue(CombatUtil.canBlock(bears));
            bears.addPTBoost(1, 0, game.getNextTimestamp(), 0);
            AssertJUnit.assertFalse("only the search is remembered", CombatUtil.canBlock(bears));
            return null;
        });
    }

    @Test
    public void aCopyInCombatStandsInForItsCard() {
        Game game = initAndCreateGame();
        Player p = game.getPlayers().get(1);
        Card bears = addCard("Grizzly Bears", p);
        Card copy = CardCopyService.getLKICopy(bears);
        bears.addStaticAbility("Mode$ CantBlock | ValidCard$ Creature | Description$ Creatures can't block.");

        AssertJUnit.assertTrue(StaticAbilityCantAttackBlock.cantBlock(bears));
        AssertJUnit.assertFalse("the copy is asked instead of its card", StaticAbilityCantAttackBlock.cantBlock(copy));
    }

    @Test
    public void aDeclaredAttackerNoLongerPays() {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);
        Card elves = addCard("Llanowar Elves", ai);
        elves.setSickness(false);
        game.getPhaseHandler().devModeSet(PhaseType.COMBAT_DECLARE_ATTACKERS, ai);
        Combat combat = new Combat(ai);
        game.getPhaseHandler().setCombat(combat);

        game.getReplacementHandler().withStableCantHappenChecks(() -> {
            AssertJUnit.assertTrue(ComputerUtilMana.getAvailableManaSources(ai, true).contains(elves));
            combat.addAttacker(elves, game.getPlayers().get(0));
            AssertJUnit.assertFalse("it will be tapped", ComputerUtilMana.getAvailableManaSources(ai, true).contains(elves));
            combat.removeFromCombat(elves);
            AssertJUnit.assertTrue(ComputerUtilMana.getAvailableManaSources(ai, true).contains(elves));
            return null;
        });
    }

    @Test
    public void triggersAreCollectedAgainAfterAChange() {
        Game game = initAndCreateGame();
        Player p = game.getPlayers().get(1);
        Card attacker = addCard("Grizzly Bears", game.getPlayers().get(0));
        Card absent = addCardToZone("Grizzly Bears", game.getPlayers().get(0), ZoneType.Hand);
        Card blocker = addCard("Grizzly Bears", p);
        Card host = addCard("Ornithopter", p);
        game.getPhaseHandler().setCombat(new Combat(game.getPlayers().get(0)));
        addBlockPump(absent, "Hand");

        game.getReplacementHandler().withStableCantHappenChecks(() -> {
            AssertJUnit.assertEquals(2, ComputerUtilCombat.predictPowerBonusOfBlocker(absent, blocker, true));
            AssertJUnit.assertEquals("another attacker's trigger is not kept", 0, ComputerUtilCombat.predictPowerBonusOfBlocker(attacker, blocker, true));
            addBlockPump(host, "Battlefield");
            AssertJUnit.assertEquals("remembered while nothing happened", 0, ComputerUtilCombat.predictPowerBonusOfBlocker(attacker, blocker, true));
            game.fireEvent(new GameEventTurnEnded());
            AssertJUnit.assertEquals(2, ComputerUtilCombat.predictPowerBonusOfBlocker(attacker, blocker, true));
            return null;
        });
    }

    private static void addBlockPump(Card host, String zone) {
        host.setSVar("TrigPump", "DB$ Pump | Defined$ TriggeredBlocker | NumAtt$ 2");
        host.addTrigger(TriggerHandler.parseTrigger("Mode$ Blocks | ValidCard$ Creature | TriggerZones$ " + zone
                + " | Execute$ TrigPump | TriggerDescription$ Blocking creatures get +2/+0.", host, true));
    }

    @Test
    public void keywordAbilitiesAreCollectedAgainAfterAChange() {
        Game game = initAndCreateGame();
        Player p = game.getPlayers().get(1);
        Card bears = addCard("Grizzly Bears", p);
        List<String> firstStrike = List.of("First Strike");

        game.getReplacementHandler().withStableCantHappenChecks(() -> {
            AssertJUnit.assertFalse(ComputerUtilCombat.canGainKeyword(bears, firstStrike, null));
            bears.addSpellAbility(AbilityFactory.getAbility("AB$ Pump | Cost$ 0 | Defined$ Self | KW$ First Strike", bears));
            AssertJUnit.assertFalse("remembered while nothing happened", ComputerUtilCombat.canGainKeyword(bears, firstStrike, null));
            game.fireEvent(new GameEventTurnEnded());
            AssertJUnit.assertTrue(ComputerUtilCombat.canGainKeyword(bears, firstStrike, null));
            return null;
        });
        AssertJUnit.assertTrue(ComputerUtilCombat.canGainKeyword(bears, firstStrike, null));
    }

    @Test
    public void aCardThatBecomesASagaGetsItsReplacementEffect() {
        Game game = initAndCreateGame();
        Card bears = addCard("Grizzly Bears", game.getPlayers().get(1));

        int before = bears.getReplacementEffects().size();
        long timestamp = game.getNextTimestamp();
        bears.addChangedCardTypes(CardType.parse("Enchantment Saga", false), null, false, Set.of(), timestamp, 0, false, false);
        int asSaga = bears.getReplacementEffects().size();
        bears.removeChangedCardTypes(timestamp, 0, false);
        AssertJUnit.assertTrue("entering with a lore counter", asSaga > before);
        AssertJUnit.assertEquals(before, bears.getReplacementEffects().size());
    }
}
