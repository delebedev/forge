package forge.game.phase;

import forge.game.Game;
import forge.game.card.Card;
import forge.game.combat.Combat;
import forge.game.combat.CombatUtil;
import forge.game.cost.Cost;
import forge.game.player.Player;
import forge.game.player.PlayerController.AttackCostResult;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class AttackCostPayment {
    private AttackCostPayment() {
    }

    static AttackCostResult offer(Game game, Combat combat, List<Card> optional) {
        Map<Card, Cost> costs = new LinkedHashMap<>();
        Player payer = null;
        for (Card card : combat.getAttackers()) {
            Cost cost = CombatUtil.getAttackCost(game, card, combat.getDefenderByAttacker(card), optional);
            if (cost == null || cost.getCostParts().isEmpty()) {
                continue;
            }
            // One player cannot roll back a different teammate's payment.
            if (payer != null && payer != card.getController()) {
                return AttackCostResult.NOT_HANDLED;
            }
            payer = card.getController();
            costs.put(card, cost);
        }
        if (payer == null) {
            return AttackCostResult.NOT_HANDLED;
        }
        // Choosing someone else's attackers does not give control over their mana.
        Player declarer = payer.getDeclaresAttackers();
        if (declarer != null && declarer != payer) {
            return AttackCostResult.NOT_HANDLED;
        }
        return payer.getController().payAttackCosts(payer, Collections.unmodifiableMap(costs));
    }
}
