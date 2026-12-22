package forge.ai;

import org.testng.Assert;
import org.testng.annotations.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * A replay that follows a recorded cut script must decide as the recorded game did. That holds only while every clock
 * read that can change an AI decision goes through {@link forge.util.AITimeoutTracker#nanoTime()}: the cut journal
 * covers it, and a test that scales it reaches every read. This test fails on any other clock read in the engine's
 * sources that is not listed here with why it cannot change what the AI plays, or that is not in a search that marks a
 * replay reaching it.
 */
public class AiClockReadsTest {
    private static final Pattern CLOCK = Pattern.compile(
            "System\\.(nanoTime|currentTimeMillis)\\(|new Date\\(|Calendar\\.getInstance\\(|Instant\\.now\\("
                    + "|LocalDate(Time)?\\.now\\(|new StopWatch\\(|Clock\\.system");

    /** Source file, relative to its module's java root -> how many reads, and why none can change a play. */
    private static final Map<String, Read> ALLOWED = Map.ofEntries(
            allow("forge/util/AITimeoutTracker.java", 2, "the AI's clock itself"),
            allow("forge/ai/simulation/SpellAbilityPicker.java", 2, "times a search for its log line"),
            allow("forge/ai/AvailableActions.java", 2, "the human player's action hints, never the AI's choice"),
            allow("forge/game/phase/PhaseHandler.java", 1, "times a turn for the log"),
            allow("forge/game/GameLog.java", 1, "log entry time"),
            allow("forge/game/GameLogFormatter.java", 1, "log entry time"),
            allow("forge/game/GameFormat.java", 1, "format legality by release date, fixed for a game"),
            allow("forge/card/CardDb.java", 2, "printings by release date, fixed for a game"),
            allow("forge/card/CardEdition.java", 1, "edition release dates, fixed for a game"),
            allow("forge/util/TextUtil.java", 1, "text formatting"),
            allow("forge/StaticData.java", 1, "card data load by date, before a game"),
            allow("forge/FTrace.java", 4, "trace timing"),
            allow("forge/CardStorageReader.java", 3, "card load timing"),
            allow("forge/deck/DeckRecognizer.java", 1, "deck import by release date"),
            allow("forge/deck/DeckBase.java", 1, "deck metadata time"));

    /** AI searches on the system clock: no replaying host turns them on, and each marks a replay where it starts. */
    private static final List<String> UNJOURNALED = List.of(
            "forge/ai/simulation/FlatMonteCarloPicker.java", "forge/ai/simulation/StormSolver.java");

    private record Read(int count, String why) { }

    private static Map.Entry<String, Read> allow(final String file, final int count, final String why) {
        return Map.entry(file, new Read(count, why));
    }

    @Test
    public void everyClockReadThatCanChangeAPlayGoesThroughTheAiClock() throws IOException {
        final Map<String, Integer> found = new TreeMap<>();
        final List<String> unjournaled = new ArrayList<>();
        for (final String module : List.of("forge-core", "forge-game", "forge-ai")) {
            final Path root = Paths.get("..", module, "src", "main", "java");
            Assert.assertTrue(Files.isDirectory(root), "missing sources: " + root.toAbsolutePath());
            try (Stream<Path> files = Files.walk(root)) {
                for (final Path file : (Iterable<Path>) files.filter(f -> f.toString().endsWith(".java"))::iterator) {
                    final String name = root.relativize(file).toString().replace('\\', '/');
                    final String text = Files.readString(file);
                    if (text.contains("AITimeoutTracker.markUnjournaledSearch();")) {
                        unjournaled.add(name);
                        continue;
                    }
                    final long reads = CLOCK.matcher(text).results().count();
                    if (reads > 0) {
                        found.put(name, (int) reads);
                    }
                }
            }
        }
        final Map<String, Integer> expected = new TreeMap<>();
        ALLOWED.forEach((file, read) -> expected.put(file, read.count()));
        Assert.assertEquals(found, expected, "a clock read outside AITimeoutTracker.nanoTime(): route it through the"
                + " AI's clock, or list it here with why it cannot change a play");
        unjournaled.sort(null);
        Assert.assertEquals(unjournaled, UNJOURNALED, "only a search no replay reaches may read the system clock");
    }
}
