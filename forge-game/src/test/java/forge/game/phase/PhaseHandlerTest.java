package forge.game.phase;

import org.testng.Assert;
import org.testng.annotations.Test;

import java.lang.reflect.Modifier;

/** What the hooks do in a game is covered by PhaseHooksTest in forge-gui-desktop. */
public class PhaseHandlerTest {
    @Test
    public void hookPublicationSupportsCrossThreadTeardown() throws ReflectiveOperationException {
        for (final String hook : new String[] {"mainGameLoopStartedHook", "mainLoopStepCompletionHook",
                "attackersDeclaredCompletionHook", "blockersDeclaredCompletionHook", "combatEndedCompletionHook"}) {
            Assert.assertTrue(Modifier.isVolatile(PhaseHandler.class.getDeclaredField(hook).getModifiers()), hook);
        }
    }
}
