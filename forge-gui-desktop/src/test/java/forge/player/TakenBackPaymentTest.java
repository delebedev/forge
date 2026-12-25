package forge.player;

import java.lang.reflect.Proxy;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

import forge.ai.AITest;
import forge.card.mana.ManaCost;
import forge.card.mana.ManaCostShard;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.card.CardCollectionView;
import forge.game.cost.Cost;
import forge.game.cost.CostAdjustment;
import forge.game.mana.ManaConversionMatrix;
import forge.game.mana.ManaCostBeingPaid;
import forge.game.player.PlaySpellAbility;
import forge.game.player.Player;
import forge.game.spellability.OptionalCostValue;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import forge.gui.interfaces.IGuiGame;
import forge.util.ITriggerEvent;

/** What was tapped to help pay for a spell or ability untaps when the payment is taken back (CR 733.1). */
public class TakenBackPaymentTest extends AITest {

    private Game game;
    private Player p;
    private Collection<Card> toTap;
    private boolean pays;
    private int asked;

    @BeforeMethod
    public void setUp() {
        game = initAndCreateGame();
        p = game.getPlayers().get(1);
        toTap = List.of();
        pays = false;
        asked = 0;
        final PlayerControllerHuman controller = new PlayerControllerHuman(game, p, new LobbyPlayerHuman("human")) {
            @Override
            public Map<Card, ManaCostShard> chooseCardsForConvokeOrImprovise(final SpellAbility sa, final ManaCost cost,
                    final CardCollectionView untapped, final boolean artifacts, final boolean creatures, final Integer max) {
                asked++;
                final Map<Card, ManaCostShard> chosen = new HashMap<>();
                for (final Card c : toTap) {
                    assertTrue(untapped.contains(c), c + " can't help to pay");
                    chosen.put(c, ManaCostShard.GENERIC);
                }
                return chosen;
            }

            @Override
            public boolean applyManaToCost(final ManaCostBeingPaid toPay, final SpellAbility ability, final String prompt,
                    final ManaConversionMatrix matrix, final boolean effect) {
                return pays;
            }

            @Override
            public SpellAbility getAbilityToPlay(final Card host, final List<SpellAbility> abilities, final ITriggerEvent event) {
                return abilities.get(0);
            }

            @Override
            public List<OptionalCostValue> chooseOptionalCosts(final SpellAbility chosen, final List<OptionalCostValue> costs) {
                return costs;
            }
        };
        controller.setGui(silentGui());
        p.dangerouslySetController(controller);
    }

    private boolean play(final SpellAbility sa, final boolean completes, final Card... tapped) {
        toTap = List.of(tapped);
        pays = completes;
        asked = 0;
        final boolean played = PlaySpellAbility.playSpellAbility(p.getController(), p, sa);
        assertEquals(asked, 1, "asked for permanents to tap");
        return played;
    }

    private SpellAbility inHand(final String name) {
        return addCardToZone(name, p, ZoneType.Hand).getFirstSpellAbility();
    }

    private static SpellAbility activated(final Card c) {
        return c.getSpellAbilities().stream().filter(SpellAbility::isActivatedAbility).findFirst().orElseThrow();
    }

    @Test
    public void convokeUntaps() {
        final Card bears = addCard("Grizzly Bears", p);
        assertFalse(play(inHand("Siege Wurm"), false, bears));
        assertFalse(bears.isTapped());
        assertEquals(p.getCardsIn(ZoneType.Hand).size(), 1);
    }

    @Test
    public void improviseUntaps() {
        final Card thopter = addCard("Ornithopter", p);
        final SpellAbility cannoneer = inHand("Kappa Cannoneer");
        assertFalse(play(cannoneer, false, thopter));
        assertFalse(thopter.isTapped());
        assertTrue(cannoneer.getTappedForConvoke().isEmpty());
        assertEquals(p.getCardsIn(ZoneType.Hand).size(), 1);
    }

    @Test
    public void waterbendInASpellCostUntaps() {
        final Card bears = addCard("Grizzly Bears", p);
        final Card thopter = addCard("Ornithopter", p);
        assertFalse(play(inHand("Spirit Water Revival"), false, bears, thopter));
        assertFalse(bears.isTapped());
        assertFalse(thopter.isTapped());
    }

    @Test
    public void waterbendInAnActivationCostUntaps() {
        final Card koi = addCard("Giant Koi", p);
        final Card bears = addCard("Grizzly Bears", p);
        assertFalse(play(activated(koi), false, bears));
        assertFalse(bears.isTapped());
    }

    @Test
    public void creaturesTappedForAnActivationCostUntap() {
        final Card epic = addCard("Heirloom Epic", p);
        final Card bears = addCard("Grizzly Bears", p);
        assertFalse(play(activated(epic), false, bears));
        assertFalse(bears.isTapped());
        assertFalse(epic.isTapped());
    }

    @Test
    public void waterbendDeclinedDuringResolutionUntaps() {
        final Card koi = addCard("Giant Koi", p);
        final Card bears = addCard("Grizzly Bears", p);
        toTap = List.of(bears);
        final SpellAbility resolving = new SpellAbility.EmptySa(koi, p);
        final Cost cost = CostAdjustment.adjust(new Cost("Waterbend<2>", true), resolving, true);
        assertFalse(PlaySpellAbility.payCostDuringAbilityResolve(p.getController(), p, cost, resolving, null));
        assertEquals(asked, 1, "asked for permanents to tap");
        assertFalse(bears.isTapped());
    }

    @Test
    public void aCompletedPaymentStaysTapped() {
        final Card thopter = addCard("Ornithopter", p);
        final SpellAbility cannoneer = inHand("Kappa Cannoneer");
        assertTrue(play(cannoneer, true, thopter));
        assertTrue(thopter.isTapped());
        assertEquals(game.getStack().size(), 1);
        // an artifact tapped for improvise did not convoke the spell
        assertTrue(game.getStack().peekAbility().getTappedForConvoke().isEmpty());
    }

    @Test
    public void takingBackASecondActivationLeavesTheFirstPaid() {
        final Card koi = addCard("Giant Koi", p);
        final Card first = addCard("Grizzly Bears", p);
        final Card second = addCard("Hill Giant", p);
        assertTrue(play(activated(koi), true, first));
        assertFalse(play(activated(koi), false, second));
        assertTrue(first.isTapped());
        assertFalse(second.isTapped());
        assertEquals(game.getStack().size(), 1);
    }

    private static IGuiGame silentGui() {
        return (IGuiGame) Proxy.newProxyInstance(IGuiGame.class.getClassLoader(), new Class<?>[] {IGuiGame.class},
                (proxy, method, args) -> {
                    final Class<?> type = method.getReturnType();
                    if (type == boolean.class) {
                        return false;
                    }
                    return type == int.class ? 0 : null;
                });
    }
}
