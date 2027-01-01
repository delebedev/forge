package forge.game.combat;

import forge.game.card.Card;
import forge.game.player.Player;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.BooleanSupplier;

/** Keeps the defending team's provisional assignments editable until the combined block is legal. */
public final class TeamBlockDeclaration {
    private record Block(Card attacker, Card blocker) {}

    private final Combat combat;
    private final Player defender;
    private final Set<Block> fixed;
    private final Set<Player> replaced = new HashSet<>();
    private final Set<Player> checkedReplacement = new HashSet<>();

    public TeamBlockDeclaration(final Combat combat, final Player defender) {
        this.combat = combat;
        this.defender = defender;
        fixed = assignments();
    }

    /** If the declaration was replaced, keep the effect's result and do not run it again on retry. */
    public boolean replace(final Player member, final BooleanSupplier replacement) {
        if (!checkedReplacement.add(member)) {
            return wasReplaced(member);
        }
        final Set<Block> before = assignments();
        if (!replacement.getAsBoolean()) {
            return false;
        }
        final Set<Block> added = assignments();
        added.removeAll(before);
        fixed.addAll(added);
        replaced.add(member);
        return true;
    }

    public boolean wasReplaced(final Player member) {
        return replaced.contains(member);
    }

    /** Withdraw the rejected part of the proposal, leaving unaffected blocks as part of the next proposal. */
    public String withdrawRejected() {
        final CombatUtil.BlockRestrictionViolation rejected = CombatUtil.teamBlockViolation(combat, defender);
        if (rejected == null) {
            return null;
        }
        CombatUtil.BlockRestrictionViolation current = rejected;
        do {
            final CombatUtil.BlockRestrictionViolation violation = current;
            final Set<Block> proposed = assignments();
            proposed.removeAll(fixed);
            if (violation.attacker() != null) {
                proposed.removeIf(block -> !block.attacker().equals(violation.attacker()));
            } else if (violation.blocker() != null) {
                proposed.removeIf(block -> !block.blocker().equals(violation.blocker()));
            }
            if (proposed.isEmpty()) {
                break;
            }
            for (final Block block : proposed) {
                combat.removeBlockAssignment(block.attacker(), block.blocker());
            }
            current = CombatUtil.teamBlockViolation(combat, defender);
        } while (current != null);
        final boolean needsPlayer = current != null;
        if (defender.getSharedTeam().stream().noneMatch(member -> !wasReplaced(member) && CombatUtil.canBlock(member, combat)
                && (!needsPlayer || !member.getController().isAI()))) {
            if (current != null) {
                throw new IllegalStateException("No defender can redeclare the rejected block: " + current.message());
            }
            return null;
        }
        return rejected.message();
    }

    private Set<Block> assignments() {
        final Set<Block> result = new LinkedHashSet<>();
        for (final Card attacker : combat.getAttackers()) {
            if (defender.sharesTeamWith(combat.getDefenderPlayerByAttacker(attacker))) {
                for (final Card blocker : combat.getBlockers(attacker)) {
                    if (defender.sharesTeamWith(blocker.getController())) {
                        result.add(new Block(attacker, blocker));
                    }
                }
            }
        }
        return result;
    }
}
