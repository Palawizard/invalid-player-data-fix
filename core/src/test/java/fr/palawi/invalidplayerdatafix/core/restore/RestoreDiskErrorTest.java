package fr.palawi.invalidplayerdatafix.core.restore;

import static fr.palawi.invalidplayerdatafix.core.restore.RestoreBench.PLAYER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import fr.palawi.invalidplayerdatafix.core.incident.EntryStatus;
import fr.palawi.invalidplayerdatafix.core.nbt.NbtCompound;
import fr.palawi.invalidplayerdatafix.core.nbt.NbtIo;
import fr.palawi.invalidplayerdatafix.core.nbt.NbtValue;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/**
 * A restore while the disk cannot read an incident: each entry must end up in the data once,
 * whenever the folder comes back. A link to itself is a folder the disk cannot answer for.
 */
@EnabledOnOs({OS.LINUX, OS.MAC})
class RestoreDiskErrorTest {
    @TempDir
    Path world;

    private RestoreBench bench;
    private String incident;

    @BeforeEach
    void rescue() throws IOException {
        bench = new RestoreBench(world);
        incident = bench.rescueSlot17();
        Restorer.queue(bench.root, PLAYER, incident, "all");
    }

    @Test
    void anUnreadableEntryStaysQueuedAndTheOthersGoBack() throws IOException {
        String second = bench.rescue("inv.17");
        Restorer.queue(bench.root, PLAYER, second, "all");
        hide(second);

        bench.join();

        assertEquals(1, bench.restoredStacks().size());
        assertEquals(EntryStatus.RESTORED, bench.status(incident));
        assertEquals(List.of(new RestoreQueue.Item(second, "inv.17")), bench.unread);
        assertEquals(bench.unread, RestoreQueue.read(bench.root, PLAYER));

        show(second);
        bench.join();
        assertEquals(2, bench.restoredStacks().size());
        assertEquals(EntryStatus.RESTORED, bench.status(second));
    }

    @Test
    void anEntryThatNeverReachedTheDataIsNotCountedAsRestored() throws IOException {
        byte[] before = Files.readAllBytes(bench.playerFile);
        String backup = bench.beforeRead().orElseThrow().backup().getFileName().toString();
        Files.write(bench.playerFile, before);
        hide(backup);
        assertThrows(IOException.class, bench::beforeRead);
        show(backup);
        play();

        bench.join();

        assertEquals(1, bench.restoredStacks().size());
        assertEquals(EntryStatus.RESTORED, bench.status(incident));
    }

    @Test
    void anEntryInTheDataIsNotRestoredTwice() throws IOException {
        bench.beforeRead();
        hide(incident);
        assertThrows(IOException.class, bench::beforeRead);
        show(incident);

        bench.join();

        assertEquals(EntryStatus.RESTORED, bench.status(incident));
        assertEquals(
                List.of("inv.17"),
                Restorer.queue(bench.root, PLAYER, incident, "all").alreadyRestored());
        assertEquals(1, bench.restoredStacks().size());
    }

    @Test
    void stacksThatDroppedDoNotDropAgainWhenANoteFails() throws IOException {
        NbtCompound stack = new NbtCompound().put("id", NbtValue.ofString("minecraft:brick"));
        RestorePending.Loose loose =
                new RestorePending.Loose(stack, Optional.empty()).of(new RestoreQueue.Item(incident, "inv.17"));
        new RestorePending("20260101-000000", "absent", List.of(), List.of(loose, loose)).write(bench.root, PLAYER);
        RestoreJoin.Delivery delivery = RestoreJoin.afterJoin(bench.root, PLAYER, RestoreJoin.End.joined());
        assertEquals(2, delivery.drops().size());
        hide(incident);

        assertThrows(
                IOException.class,
                () -> RestoreJoin.delivered(
                        bench.root,
                        PLAYER,
                        delivery,
                        List.of(),
                        List.of(delivery.drops().get(1))));

        assertFalse(Files.exists(RestorePending.file(bench.root, PLAYER)));
    }

    @Test
    void anUnreadStackWhoseStatusCannotBeWrittenIsTriedAgain() throws IOException {
        bench.fillInventory();
        bench.beforeRead();
        RestoreJoin.Delivery delivery = RestoreJoin.afterJoin(bench.root, PLAYER, RestoreJoin.End.joined());
        assertEquals(1, delivery.drops().size());
        hide(incident);

        assertThrows(
                IOException.class,
                () -> RestoreJoin.delivered(bench.root, PLAYER, delivery, delivery.drops(), List.of()));

        assertTrue(RestorePending.read(bench.root, PLAYER).isPresent());
        show(incident);
        assertEquals(1, bench.end(RestoreJoin.End.joined()).size());
    }

    private void play() throws IOException {
        NbtCompound data = NbtIo.read(bench.playerFile);
        data.put("XpLevel", NbtValue.ofInt(30));
        bench.write(data);
    }

    private Path folder(String name) {
        return bench.root.resolve(PLAYER.toString()).resolve(name);
    }

    private void hide(String name) throws IOException {
        Files.move(folder(name), world.resolve(name));
        Files.createSymbolicLink(folder(name), folder(name));
    }

    private void show(String name) throws IOException {
        Files.delete(folder(name));
        Files.move(world.resolve(name), folder(name));
    }
}
