package forge.game.event;

import forge.game.player.Player;
import forge.game.player.PlayerView;
import forge.util.Lang;
import forge.util.TextUtil;

/**
 * gainSourceId is the card that supplied a gain, or zero for losses and changes without a source.
 * cause is the ability that changed the life, or null; its costPayment marks life paid.
 * damage marks a loss caused by damage: it can cover hits from several sources, so it has no cause; the damage
 * events before it name them.
 */
public record GameEventPlayerLivesChanged(PlayerView player, int oldLives, int newLives, int gainSourceId,
                                          GameEventZoneChangeCause cause, boolean damage) implements GameEvent {

    public GameEventPlayerLivesChanged(PlayerView player, int oldLives, int newLives, int gainSourceId) {
        this(player, oldLives, newLives, gainSourceId, null, false);
    }

    public GameEventPlayerLivesChanged(PlayerView player, int oldLives, int newLives) {
        this(player, oldLives, newLives, 0);
    }

    public GameEventPlayerLivesChanged(Player player, int oldLives, int newLives) {
        this(PlayerView.get(player), oldLives, newLives);
    }

    @Override
    public <T> T visit(IGameEventVisitor<T> visitor) {
        return visitor.visit(this);
    }

    @Override
    public String toString() {
        return TextUtil.concatWithSpace(Lang.getInstance().getPossesive(player.getName()),"lives changed:",  String.valueOf(oldLives),"->", String.valueOf(newLives));
    }
}
