package forge.game;

import forge.game.card.Card;
import forge.game.spellability.SpellAbility;

import java.util.List;
import java.util.function.Consumer;

/** Reports the producer and timestamp of effects whose applied layers can be read from the card. */
public final class ContinuousEffectObserver {
    public enum Kind { ANIMATION, CONTROL }

    public enum EndCondition { END_OF_TURN, WHILE_SOURCE_TAPPED, UNSPECIFIED }

    public record Application(Card target, SpellAbility cause, long timestamp, Kind kind, EndCondition endCondition) {}

    private Consumer<Application> listener;

    public void setListener(final Consumer<Application> listener) {
        this.listener = listener;
    }

    public void animationApplied(final Card target, final SpellAbility cause, final long timestamp, final String duration) {
        if (listener == null) {
            return;
        }
        final EndCondition endCondition =
                duration == null ? EndCondition.END_OF_TURN
                        : "UntilUntaps".equals(duration) ? EndCondition.WHILE_SOURCE_TAPPED : EndCondition.UNSPECIFIED;
        listener.accept(new Application(target, cause, timestamp, Kind.ANIMATION, endCondition));
    }

    public void controlApplied(final Card target, final SpellAbility cause, final long timestamp, final List<String> duration) {
        if (listener == null) {
            return;
        }
        final EndCondition endCondition =
                List.of("EOT").equals(duration) ? EndCondition.END_OF_TURN : EndCondition.UNSPECIFIED;
        listener.accept(new Application(target, cause, timestamp, Kind.CONTROL, endCondition));
    }
}
