package forge.game.event;

import forge.game.player.Player;
import forge.game.player.PlayerView;
import forge.game.spellability.SpellAbility;
import forge.game.spellability.SpellAbilityView;

/**
 * One die whose result is final: after ignored dice, rerolls and every modifier. {@link GameEventRollDie} fires
 * earlier, as the die is thrown. {@code sa} is the root of the spell or ability that rolled, or null for a roll the
 * rules ask for. An ignored die keeps the number it showed.
 */
public record GameEventDieResult(PlayerView roller, SpellAbilityView sa, int sides, int naturalResult, int result, boolean ignored) implements GameEvent {

    public GameEventDieResult(final Player roller, final SpellAbility sa, final int sides, final int naturalResult, final int result, final boolean ignored) {
        this(PlayerView.get(roller), SpellAbilityView.get(sa == null ? null : sa.getRootAbility()), sides, naturalResult, result, ignored);
    }

    @Override
    public <T> T visit(IGameEventVisitor<T> visitor) {
        return visitor.visit(this);
    }
}
