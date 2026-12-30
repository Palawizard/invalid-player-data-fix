package fr.palawi.invalidplayerdatafix.core.restore;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import fr.palawi.invalidplayerdatafix.core.incident.WorldFolders;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The players of a real 0.1.0 folder (scripts/fixtures/README.md) who have a restore waiting. */
class WaitingPlayersTest {
    private static final Path FORMER = Path.of("../scripts/fixtures/0.1.0/world/playerdatarescue");
    private static final UUID PLAYER = UUID.fromString("422e1f9b-773c-337f-ba88-76d471030d8a");

    @TempDir
    Path world;

    private final WaitingPlayers waiting = new WaitingPlayers();
    private final WorldFolders folders = new WorldFolders(choice -> {});

    @Test
    void aBackupThatReplacesTheWorldIsReadByTheNextServer() throws IOException {
        Object first = new Object();
        assertTrue(waiting.of(first, () -> folders.root(world)).isEmpty());

        Path former = world.resolve("playerdatarescue");
        copy(former);
        Restorer.queue(former, PLAYER, "20261227-132237", "all");

        assertEquals(Set.of(PLAYER), waiting.of(new Object(), () -> folders.root(world)));
    }

    @Test
    void oneServerReadsTheDiskOnce() throws IOException {
        Object server = new Object();
        waiting.of(server, () -> world).add(PLAYER);

        assertEquals(Set.of(PLAYER), waiting.of(server, () -> {
            throw new AssertionError("read again");
        }));
    }

    private static void copy(Path to) throws IOException {
        try (Stream<Path> files = Files.walk(FORMER)) {
            for (Path file : files.toList()) {
                Files.copy(file, to.resolve(FORMER.relativize(file).toString()));
            }
        }
    }
}
