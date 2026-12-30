package fr.palawi.invalidplayerdatafix.core.restore;

import static fr.palawi.invalidplayerdatafix.core.restore.RestoreBench.PLAYER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import fr.palawi.invalidplayerdatafix.core.incident.EntryStatus;
import fr.palawi.invalidplayerdatafix.core.incident.IncidentFiles;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/** The commands of SPEC.md section 7 on S1Bot's set-aside slot 17 ({@link RestoreBench}). */
class RestorerTest {
    @TempDir
    Path world;

    private RestoreBench bench;
    private String incident;

    @BeforeEach
    void rescueSlot17() throws Exception {
        bench = new RestoreBench(world);
        incident = bench.rescueSlot17();
    }

    @Test
    void aRestoreWaitsForTheNextJoin() throws Exception {
        Restorer.Queued queued = Restorer.queue(bench.root, PLAYER, incident, "all");

        assertEquals(List.of("inv.17"), queued.queued());
        assertEquals(EntryStatus.QUARANTINED, bench.status(incident));
        assertEquals(0, bench.restoredStacks().size());
        assertTrue(Files.isRegularFile(RestoreQueue.file(bench.root, PLAYER)));
    }

    @Test
    void restoringTwiceChangesNothing() throws Exception {
        Restorer.queue(bench.root, PLAYER, incident, "all");
        bench.join();

        Restorer.Queued again = Restorer.queue(bench.root, PLAYER, incident, "all");
        bench.join();

        assertTrue(again.queued().isEmpty());
        assertEquals(List.of("inv.17"), again.alreadyRestored());
        assertEquals(1, bench.restoredStacks().size());
    }

    @Test
    void queuingTwiceBeforeTheJoinRestoresOnce() throws Exception {
        Restorer.queue(bench.root, PLAYER, incident, "inv.17");
        Restorer.queue(bench.root, PLAYER, incident, "all");

        assertEquals(1, RestoreQueue.read(bench.root, PLAYER).size());
        bench.join();
        assertEquals(1, bench.restoredStacks().size());
    }

    @Test
    void anEntryOnItsWayIntoTheDataIsNeitherQueuedNorDismissed() throws Exception {
        Restorer.queue(bench.root, PLAYER, incident, "all");
        bench.beforeRead();

        Restorer.Queued again = Restorer.queue(bench.root, PLAYER, incident, "inv.17");
        List<String> dismissed = Restorer.dismiss(bench.root, PLAYER, incident, "inv.17");

        assertTrue(again.queued().isEmpty());
        assertTrue(again.notRestorable().get("inv.17").contains("current join"));
        assertTrue(dismissed.isEmpty());
        assertEquals(EntryStatus.QUARANTINED, bench.status(incident));
    }

    @Test
    void dismissTakesTheEntryOutOfTheQueueAndKeepsItsData() throws Exception {
        Restorer.queue(bench.root, PLAYER, incident, "all");

        List<String> dismissed = Restorer.dismiss(bench.root, PLAYER, incident, "all");

        assertEquals(List.of("inv.17"), dismissed);
        assertEquals(EntryStatus.DISMISSED, bench.status(incident));
        assertFalse(Files.exists(RestoreQueue.file(bench.root, PLAYER)));
        assertTrue(bench.entry(incident).payload().isPresent());
        // "all" leaves a dismissed entry alone; naming it still restores it (SPEC.md section 7).
        assertTrue(Restorer.queue(bench.root, PLAYER, incident, "all").queued().isEmpty());
        assertEquals(
                List.of("inv.17"),
                Restorer.queue(bench.root, PLAYER, incident, "inv.17").queued());
    }

    @Test
    void aRestoredEntryCannotBeDismissed() throws Exception {
        Restorer.queue(bench.root, PLAYER, incident, "all");
        bench.join();

        assertTrue(Restorer.dismiss(bench.root, PLAYER, incident, "inv.17").isEmpty());
        assertEquals(EntryStatus.RESTORED, bench.status(incident));
    }

    @Test
    void namingADismissedEntrySetsItAsideAgain() throws Exception {
        Restorer.dismiss(bench.root, PLAYER, incident, "inv.17");

        Restorer.queue(bench.root, PLAYER, incident, "inv.17");

        assertEquals(EntryStatus.QUARANTINED, bench.status(incident));
    }

    @Test
    void theCommandRefusesAVehicle(@TempDir Path other) throws Exception {
        RestoreBench vehicle = new RestoreBench(other, "1.21.1-forge/S4Bot.dat");
        String rescued = vehicle.rescue("vehicle");

        Restorer.Queued queued = Restorer.queue(vehicle.root, PLAYER, rescued, "all");

        assertTrue(queued.queued().isEmpty());
        assertTrue(queued.notRestorable().get("vehicle").contains("vehicles cannot be restored"));
        assertFalse(Files.exists(RestoreQueue.file(vehicle.root, PLAYER)));
    }

    @Test
    void anOfflinePlayerIsFoundByUuidOrByTheNameOfTheLatestIncident() throws Exception {
        assertEquals(Optional.of(PLAYER), IncidentFiles.findPlayer(bench.root, PLAYER.toString()));
        assertEquals(Optional.of(PLAYER), IncidentFiles.findPlayer(bench.root, "s1bot"));
        assertEquals(Optional.empty(), IncidentFiles.findPlayer(bench.root, "Nobody"));
    }

    /** A link to itself is a folder the disk cannot answer for. */
    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    void aFolderTheDiskCannotReadOnlyMattersWhenTheNameMayBeItsOwn() throws Exception {
        Path broken = bench.root.resolve("00000000-0000-0000-0000-000000000001");
        Files.createSymbolicLink(broken, broken);

        assertEquals(Optional.of(PLAYER), IncidentFiles.findPlayer(bench.root, "S1Bot"));
        assertThrows(IOException.class, () -> IncidentFiles.findPlayer(bench.root, "Nobody"));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    void anIncidentTheDiskCannotReadIsNamedAndDoesNotHideTheOthers() throws Exception {
        Path folder = bench.root.resolve(PLAYER.toString()).resolve("29990101-000000");
        Files.createSymbolicLink(folder, folder);
        List<Path> unread = new ArrayList<>();

        assertEquals(
                List.of(incident),
                IncidentFiles.incidents(bench.root, PLAYER, (path, failure) -> unread.add(path)).stream()
                        .map(path -> path.getFileName().toString())
                        .toList());
        assertEquals(List.of(folder), unread);
        assertEquals(Optional.of(PLAYER), IncidentFiles.findPlayer(bench.root, "S1Bot"));
        assertThrows(IOException.class, () -> Restorer.incidentFolder(bench.root, PLAYER, "29990101-000000"));
    }

    @Test
    void aReportThatIsNotOneCountsAsUnreadable() throws Exception {
        Path folder =
                Files.createDirectory(bench.root.resolve(PLAYER.toString()).resolve("29990101-000000"));
        Files.writeString(folder.resolve("report.json"), "{}");

        assertThrows(IOException.class, () -> IncidentFiles.read(folder));
        assertEquals(Optional.of(PLAYER), IncidentFiles.findPlayer(bench.root, "S1Bot"));
    }

    @Test
    void anUnknownIncidentOrEntryIsRefused() {
        assertThrows(
                IllegalArgumentException.class, () -> Restorer.queue(bench.root, PLAYER, "20260101-000000", "all"));
        assertThrows(IllegalArgumentException.class, () -> Restorer.queue(bench.root, PLAYER, incident, "inv.3"));
        assertThrows(IllegalArgumentException.class, () -> Restorer.queue(bench.root, PLAYER, "../x", "all"));
        assertThrows(IllegalArgumentException.class, () -> Restorer.dismiss(bench.root, PLAYER, "../x", "all"));
    }
}
