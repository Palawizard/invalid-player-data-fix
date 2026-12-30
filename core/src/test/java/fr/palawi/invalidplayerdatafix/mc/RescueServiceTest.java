package fr.palawi.invalidplayerdatafix.mc;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import fr.palawi.invalidplayerdatafix.core.Fixtures;
import fr.palawi.invalidplayerdatafix.core.attribution.ModResolver;
import fr.palawi.invalidplayerdatafix.core.incident.EntryStatus;
import fr.palawi.invalidplayerdatafix.core.incident.IncidentFiles;
import fr.palawi.invalidplayerdatafix.core.incident.IncidentStore;
import fr.palawi.invalidplayerdatafix.core.nbt.NbtCompound;
import fr.palawi.invalidplayerdatafix.core.nbt.NbtIo;
import fr.palawi.invalidplayerdatafix.core.nbt.NbtValue;
import fr.palawi.invalidplayerdatafix.core.restore.RestorePending;
import fr.palawi.invalidplayerdatafix.core.restore.RestoreQueue;
import fr.palawi.invalidplayerdatafix.core.restore.Restorer;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/** The rescue of a join, on real player files and a game that is a {@link FakeJoin}. */
class RescueServiceTest {
    private static final String BROKEN = "1.20.1-fabric/S2Bot.dat";

    @TempDir
    Path world;

    @TempDir
    Path config;

    private final Object server = new Object();
    /** Its own for each test: the service remembers players for as long as the process runs. */
    private final UUID player = UUID.randomUUID();

    @BeforeEach
    void start() {
        RescueService.init(new Loader(config), "test");
    }

    @Test
    void aMessageThatCannotBeSentKeepsTheRescuedPlayer() throws IOException {
        FakeJoin join = new FakeJoin(server, world, player, BROKEN);
        join.messagesFail = true;

        assertTrue(join.fail());

        assertEquals(List.of("save", "player", "operators"), join.events);
        assertEquals("rescued", onlyIncident().outcome());
    }

    @Test
    void aFailureThatIsNotInTheDataStopsTheRescuesOfThatServerOnly() throws IOException {
        FakeJoin first = new FakeJoin(server, world, player, BROKEN);
        first.placementFails = true;
        assertFalse(first.fail());
        assertEquals("not_data_related", onlyIncident().outcome());

        assertFalse(new FakeJoin(server, world, player, BROKEN).fail());
        assertTrue(new FakeJoin(new Object(), world, player, BROKEN).fail());
    }

    @Test
    void aPreviousSaveTheGameCannotLoadIsReportedAsLost() throws IOException {
        FakeJoin join = unreadable();

        assertTrue(RescueService.previousSave(player).isPresent());
        RescueService.previousSaveFailed(player, join.name(), new IOException("cannot load"));
        assertEquals(Optional.empty(), RescueService.previousSave(player));
        RescueService.onLoginFinished(join);

        assertEquals("unreadable_file", onlyIncident().outcome());
    }

    @Test
    void anUnreadableFileIsReportedEvenWhenTheSaveFails() throws IOException {
        FakeJoin join = unreadable();
        join.saveFails = true;

        RescueService.onLoginFinished(join);

        assertEquals("previous_save", onlyIncident().outcome());
        assertEquals(List.of("save", "player", "operators"), join.events);
    }

    /** A link to itself is a folder the disk cannot answer for. */
    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    void theUnreadableFolderOfAnotherPlayerDoesNotStopARestore() throws IOException {
        FakeJoin join = new FakeJoin(server, world, player, BROKEN);
        assertTrue(join.fail());
        assertFalse(NbtIo.read(join.file).contains("pdrtest:broken"));
        Path root = root();
        String incident = onlyFolder().getFileName().toString();
        Restorer.queue(root, player, incident, "all");
        Path broken = root.resolve(UUID.randomUUID().toString());
        Files.createSymbolicLink(broken, broken);

        RestoreService.beforeRead(new FakeJoin(new Object(), world, player, BROKEN));

        assertTrue(NbtIo.read(join.file).contains("pdrtest:broken"));
        assertFalse(Files.exists(RestoreQueue.file(root, player)));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    void aRestoreWaitsForAnIncidentTheDiskCannotRead() throws IOException {
        FakeJoin join = new FakeJoin(server, world, player, BROKEN);
        assertTrue(join.fail());
        Path incident = onlyFolder();
        Restorer.queue(root(), player, incident.getFileName().toString(), "all");
        Path away = Files.move(incident, world.resolve("away"));
        Files.createSymbolicLink(incident, incident);

        RestoreService.beforeRead(new FakeJoin(new Object(), world, player, BROKEN));

        assertTrue(Files.exists(RestoreQueue.file(root(), player)));
        assertFalse(NbtIo.read(join.file).contains("pdrtest:broken"));
        Files.delete(incident);
        Files.move(away, incident);
        RestoreService.beforeRead(new FakeJoin(new Object(), world, player, BROKEN));
        assertTrue(NbtIo.read(join.file).contains("pdrtest:broken"));
    }

    @Test
    void aDropAnotherModFailsOnDoesNotDropTheOthersAgain() throws IOException {
        NbtCompound stack = new NbtCompound().put("id", NbtValue.ofString("minecraft:brick"));
        RestorePending.Loose loose = new RestorePending.Loose(stack, Optional.empty());
        new RestorePending("20260101-000000", "absent", List.of(), List.of(loose, loose, loose)).write(root(), player);
        FakeJoin join = new FakeJoin(server, world, player, BROKEN);
        join.dropsBeforeFailure = 1;

        RestoreService.beforeRead(join);
        RestoreService.joined(join);

        assertEquals(List.of("drop", "drop", "drop"), join.events);
        assertFalse(Files.exists(RestorePending.file(root(), player)));
    }

    @Test
    void aFileOnlyTheGameCannotLoadIsBackedUpToo() throws IOException {
        FakeJoin join = new FakeJoin(server, world, player, "1.20.1-fabric/S1Bot.dat");
        RescueService.onUnreadableFile(player, join.name(), join.file.getParent(), world, false);
        join.placed = true;

        RescueService.onLoginFinished(join);

        assertEquals("unreadable_file", onlyIncident().outcome());
        assertEquals(
                -1, Files.mismatch(join.file, onlyFolder().resolve("original").resolve(player + ".dat")));
    }

    @Test
    void anEntryInAFileTheGameCannotLoadIsNotRestored() throws IOException {
        FakeJoin join = new FakeJoin(server, world, player, BROKEN);
        assertTrue(join.fail());
        Path incident = onlyFolder();
        Restorer.queue(root(), player, incident.getFileName().toString(), "all");
        FakeJoin next = new FakeJoin(new Object(), world, player, BROKEN);
        RestoreService.beforeRead(next);
        RescueService.onUnreadableFile(player, next.name(), next.file.getParent(), world, false);
        next.placed = true;

        RestoreService.joined(next);

        assertEquals(
                EntryStatus.RESTORE_FAILED,
                IncidentFiles.read(incident).entries().get(0).status());
        assertFalse(next.events.contains("restored"));
        RescueService.onLoginFinished(next);
    }

    @Test
    void aRestoreCutByAServerStopIsQueuedAgainWhenTheGameCannotLoadTheFile() throws IOException {
        FakeJoin join = new FakeJoin(server, world, player, BROKEN);
        assertTrue(join.fail());
        Path incident = onlyFolder();
        Restorer.queue(root(), player, incident.getFileName().toString(), "all");
        FakeJoin stopped = new FakeJoin(new Object(), world, player, BROKEN);
        byte[] before = Files.readAllBytes(stopped.file);
        RestoreService.beforeRead(stopped);
        assertTrue(RestoreQueue.read(root(), player).isEmpty());
        Files.write(stopped.file, before);
        RescueService.onUnreadableFile(player, stopped.name(), stopped.file.getParent(), world, true);

        RestoreService.beforeRead(stopped);

        assertFalse(RestoreQueue.read(root(), player).isEmpty());
        assertArrayEquals(before, Files.readAllBytes(stopped.file));
        RescueService.onLoginFinished(stopped);
    }

    /** A join on 1.20.1 whose {@code .dat} is cut in half, with a readable {@code .dat_old}. */
    private FakeJoin unreadable() throws IOException {
        FakeJoin join = new FakeJoin(server, world, player, "1.20.1-fabric/S5Bot.dat");
        Files.copy(Fixtures.path("1.20.1-fabric/S5Bot.dat_old"), join.file.resolveSibling(player + ".dat_old"));
        RescueService.onUnreadableFile(player, join.name(), join.file.getParent(), world, false);
        join.placed = true;
        return join;
    }

    private IncidentFiles.Summary onlyIncident() throws IOException {
        return IncidentFiles.read(onlyFolder());
    }

    private Path onlyFolder() throws IOException {
        List<Path> incidents = IncidentFiles.incidents(root(), player, (folder, failure) -> fail(failure));
        assertEquals(1, incidents.size());
        return incidents.get(0);
    }

    private Path root() {
        return world.resolve(IncidentStore.FOLDER);
    }

    private record Loader(Path configDirectory) implements LoaderBridge {
        @Override
        public String loaderName() {
            return "fabric";
        }

        @Override
        public String attachmentContainer() {
            return "fabric:attachments";
        }

        @Override
        public String loaderVersion() {
            return "0.20.1";
        }

        @Override
        public String modVersion() {
            return "test";
        }

        @Override
        public ModResolver mods() {
            return new ModResolver() {
                @Override
                public Optional<String> modOfClass(String className) {
                    return Optional.empty();
                }

                @Override
                public Optional<String> mixinOwner(StackTraceElement frame) {
                    return Optional.empty();
                }

                @Override
                public boolean isInstalled(String modId) {
                    return "pdrtest".equals(modId);
                }
            };
        }
    }
}
