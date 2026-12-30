package fr.palawi.invalidplayerdatafix.core.incident;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import fr.palawi.invalidplayerdatafix.core.io.FormerName;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/** The choice of a world's folder over the life of one process (SPEC.md section 6.1). */
class WorldFoldersTest {
    private static final byte[] SAVED = {1, 2, 3};

    @TempDir
    Path world;

    private final List<FormerName.Choice> choices = new ArrayList<>();
    private final WorldFolders folders = new WorldFolders(choices::add);
    private Path current;
    private Path former;

    @BeforeEach
    void paths() {
        current = world.resolve("invalidplayerdatafix");
        former = world.resolve("playerdatarescue");
    }

    @Test
    void theFormerFolderMovesOnceAndIsLoggedOnce() throws IOException {
        write(former);

        assertEquals(current, folders.root(world));
        assertEquals(current, folders.root(world));

        assertArrayEquals(SAVED, Files.readAllBytes(current.resolve("report.json")));
        assertEquals(1, choices.size());
        assertTrue(choices.get(0).moved().isPresent());
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    void aFormerFolderInUseStaysInUseEvenOnceItCouldMove() throws IOException {
        write(former);
        Set<PosixFilePermission> writable = Files.getPosixFilePermissions(world);
        Files.setPosixFilePermissions(world, PosixFilePermissions.fromString("r-xr-xr-x"));
        try {
            assertEquals(former, folders.root(world));
        } finally {
            Files.setPosixFilePermissions(world, writable);
        }

        assertEquals(former, folders.root(world));

        assertEquals(1, choices.size());
        assertTrue(choices.get(0).problem().isPresent());
        assertArrayEquals(SAVED, Files.readAllBytes(former.resolve("report.json")));
        assertFalse(Files.exists(current));
    }

    @Test
    void aBackupOf010ThatReplacesTheWorldIsTakenOver() throws IOException {
        assertEquals(current, folders.root(world), "a world without incidents");
        write(former);

        assertEquals(current, folders.root(world));

        assertFalse(Files.exists(former));
        assertArrayEquals(SAVED, Files.readAllBytes(current.resolve("report.json")));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    void aFolderInUseStaysInUseWhenTheDiskStopsAnswering() throws IOException {
        write(current);
        assertEquals(current, folders.root(world));
        Set<PosixFilePermission> readable = Files.getPosixFilePermissions(world);
        Files.setPosixFilePermissions(world, PosixFilePermissions.fromString("---------"));
        try {
            assertEquals(current, folders.root(world));
        } finally {
            Files.setPosixFilePermissions(world, readable);
        }

        assertEquals(1, choices.size());
    }

    @Test
    void theSameWorldUnderAnotherPathGetsTheSameFolder() throws IOException {
        write(former);
        Path root = folders.root(world);

        assertEquals(root, folders.root(world.resolve("region/..")));
        assertEquals(1, choices.size());
    }

    @Test
    void threadsThatAskTogetherGetTheSameFolder() throws Exception {
        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            for (int i = 0; i < 100; i++) {
                Path one = world.resolve("world" + i);
                write(one.resolve("playerdatarescue"));
                CyclicBarrier together = new CyclicBarrier(threads);
                List<Future<Path>> roots = new ArrayList<>();
                for (int t = 0; t < threads; t++) {
                    roots.add(pool.submit(() -> {
                        together.await();
                        return folders.root(one);
                    }));
                }
                for (Future<Path> root : roots) {
                    assertEquals(one.resolve("invalidplayerdatafix"), root.get());
                }
            }
        } finally {
            pool.shutdownNow();
        }
        assertEquals(100, choices.size());
    }

    private static void write(Path folder) throws IOException {
        Files.createDirectories(folder);
        Files.write(folder.resolve("report.json"), SAVED);
    }
}
