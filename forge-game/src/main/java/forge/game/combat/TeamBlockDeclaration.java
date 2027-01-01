package forge.game.combat;

import forge.game.card.Card;
import forge.game.player.Player;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.BooleanSupplier;

/** Keeps the defending team's provisional assignments editable until the combined block is legal. */
public final class TeamBlockDeclaration {
    private record Block(Card attacker, Card blocker) {
        boolean affectedBy(final CombatUtil.BlockRestrictionViolation violation) {
            return (violation.attacker() == null || attacker.equals(violation.attacker()))
                    && (violation.blocker() == null || blocker.equals(violation.blocker()));
        }
    }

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

    public boolean hasEditableBlocks(final Player member) {
        return assignments().stream().anyMatch(block -> member.equals(block.blocker().getController()) && !fixed.contains(block));
    }

    /** Withdraw the rejected part of the proposal, leaving unaffected blocks as part of the next proposal. */
    public String withdrawRejected() {
        String reason = null;
        final Set<Block> proposed = assignments();
        proposed.removeAll(fixed);
        while (!proposed.isEmpty()) {
            // Effects replace the declaration; do not punish a player for a block they cannot edit.
            // Effect assignments remain subject to the usual post-declaration cleanup.
            final CombatUtil.BlockRestrictionViolation violation = CombatUtil.teamBlockViolation(combat, defender,
                    v -> proposed.stream().anyMatch(block -> block.affectedBy(v)));
            if (violation == null) {
                break;
            }
            if (reason == null) {
                reason = violation.message();
            }
            proposed.removeIf(block -> {
                if (!block.affectedBy(violation)) {
                    return false;
                }
                combat.removeBlockAssignment(block.attacker(), block.blocker());
                return true;
            });
        }
        return reason;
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
