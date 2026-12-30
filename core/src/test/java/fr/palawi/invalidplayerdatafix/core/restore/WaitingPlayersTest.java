package fr.palawi.invalidplayerdatafix.core.restore;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import fr.palawi.invalidplayerdatafix.core.incident.WorldFolders;
import fr.palawi.invalidplayerdatafix.core.nbt.NbtCompound;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/** The players of a real 0.1.0 folder (scripts/fixtures/README.md) who have a restore waiting. */
class WaitingPlayersTest {
    private static final Path FORMER = Path.of("../scripts/fixtures/0.1.0/world/playerdatarescue");
    private static final UUID PLAYER = UUID.fromString("422e1f9b-773c-337f-ba88-76d471030d8a");

    @TempDir
    Path world;

    private final WaitingPlayers waiting = new WaitingPlayers();
    private final List<UUID> failed = new ArrayList<>();
    private final WorldFolders folders = new WorldFolders(choice -> {});

    @Test
    void aBackupThatReplacesTheWorldIsReadByTheNextServer() throws IOException {
        Object first = new Object();
        assertTrue(waiting(first, () -> folders.root(world)).isEmpty());

        Path former = world.resolve("playerdatarescue");
        copy(former);
        Restorer.queue(former, PLAYER, "20261227-132237", "all");

        assertEquals(Set.of(PLAYER), waiting(new Object(), () -> folders.root(world)));
    }

    @Test
    void aRestoreCutShortIsFoundByTheNextServer() throws IOException {
        RestorePending.Item item = new RestorePending.Item(
                new RestoreQueue.Item("20261227-132237", "key.pdrtest:broken"), List.of(), List.of());
        new RestorePending("20261230-120000", "absent", List.of(item), List.of()).write(world, PLAYER);

        assertEquals(Set.of(PLAYER), waiting(new Object(), () -> world));
    }

    @Test
    void aStackStillToDropIsFoundByTheNextServer() throws IOException {
        RestorePending.Loose stack = new RestorePending.Loose(new NbtCompound(), Optional.empty());
        new RestorePending("20261230-120000", "absent", List.of(), List.of(stack)).write(world, PLAYER);

        assertEquals(Set.of(PLAYER), waiting(new Object(), () -> world));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    void aDiskErrorIsNotRememberedAsNobodyWaiting() throws IOException {
        copy(world.resolve("root"));
        Path root = world.resolve("root");
        Restorer.queue(root, PLAYER, "20261227-132237", "all");
        Path folder = root.resolve(PLAYER.toString());
        Set<PosixFilePermission> readable = Files.getPosixFilePermissions(folder);
        Object server = new Object();
        Files.setPosixFilePermissions(folder, PosixFilePermissions.fromString("---------"));
        try {
            assertTrue(waiting(server, () -> root).isEmpty());
            assertEquals(List.of(PLAYER), failed);
        } finally {
            Files.setPosixFilePermissions(folder, readable);
        }

        assertEquals(Set.of(PLAYER), waiting(server, () -> root));
    }

    /** A link to itself is a folder the disk cannot answer for. */
    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    void aPlayerFolderTheDiskCannotReadDoesNotHideTheOthers() throws IOException {
        copy(world.resolve("root"));
        Path root = world.resolve("root");
        UUID other = UUID.fromString("00000000-0000-0000-0000-000000000001");
        Path broken = root.resolve(other.toString());
        Files.createSymbolicLink(broken, broken);
        Restorer.queue(root, PLAYER, "20261227-132237", "all");
        Object server = new Object();

        assertEquals(Set.of(PLAYER), waiting(server, () -> root));
        assertEquals(List.of(other), failed);

        Files.delete(broken);
        Files.createDirectory(broken);
        Files.copy(RestoreQueue.file(root, PLAYER), RestoreQueue.file(root, other));
        assertEquals(Set.of(PLAYER, other), waiting(server, () -> root));
    }

    @Test
    void onlyFoldersNamedAfterAPlayerAreRead() throws IOException {
        copy(world.resolve("root"));
        Path root = world.resolve("root");
        Files.createDirectories(root.resolve("notes"));
        Files.writeString(root.resolve("00000000-0000-0000-0000-000000000001"), "a file");
        Restorer.queue(root, PLAYER, "20261227-132237", "all");

        assertEquals(Set.of(PLAYER), waiting(new Object(), () -> root));
    }

    @Test
    void oneServerReadsTheDiskOnce() throws IOException {
        Object server = new Object();
        waiting(server, () -> world).add(PLAYER);

        assertEquals(Set.of(PLAYER), waiting(server, () -> {
            throw new AssertionError("read again");
        }));
    }

    private Set<UUID> waiting(Object server, Supplier<Path> root) throws IOException {
        return waiting.of(server, root, (player, failure) -> failed.add(player));
    }

    private static void copy(Path to) throws IOException {
        try (Stream<Path> files = Files.walk(FORMER)) {
            for (Path file : files.toList()) {
                Files.copy(file, to.resolve(FORMER.relativize(file).toString()));
            }
        }
    }
}
