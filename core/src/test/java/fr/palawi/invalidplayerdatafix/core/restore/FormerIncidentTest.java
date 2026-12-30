package fr.palawi.invalidplayerdatafix.core.restore;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import fr.palawi.invalidplayerdatafix.core.incident.EntryStatus;
import fr.palawi.invalidplayerdatafix.core.incident.Incident;
import fr.palawi.invalidplayerdatafix.core.incident.IncidentFiles;
import fr.palawi.invalidplayerdatafix.core.incident.IncidentRecorder;
import fr.palawi.invalidplayerdatafix.core.incident.WorldFolders;
import fr.palawi.invalidplayerdatafix.core.io.AtomicFiles;
import fr.palawi.invalidplayerdatafix.core.nbt.NbtCompound;
import fr.palawi.invalidplayerdatafix.core.nbt.NbtIo;
import fr.palawi.invalidplayerdatafix.core.nbt.NbtTag;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** An incident a real 0.1.0 server wrote (scripts/fixtures/README.md) can still be restored. */
class FormerIncidentTest {
    private static final Path FORMER = Path.of("../scripts/fixtures/0.1.0/world/playerdatarescue");
    private static final UUID PLAYER = UUID.fromString("422e1f9b-773c-337f-ba88-76d471030d8a");
    private static final String INCIDENT = "20261227-132237";
    private static final String KEY = "pdrtest:broken";

    @TempDir
    Path world;

    @Test
    void theEntrySetAsideBy010GoesBackIntoTheData() throws Exception {
        copy(FORMER, world.resolve("playerdatarescue"));
        restoreFrom(new WorldFolders(choice -> {}).root(world));
        assertFalse(Files.exists(world.resolve("playerdatarescue")));
    }

    /** SPEC.md section 6.1: a folder that could not move stays in use, and nothing may split from it. */
    @Test
    void aRestoreFromTheFormerFolderWritesNothingUnderTheNewName() throws Exception {
        Path former = world.resolve("playerdatarescue");
        copy(FORMER, former);
        restoreFrom(former);
        assertFalse(Files.exists(world.resolve("invalidplayerdatafix")));
    }

    private void restoreFrom(Path root) throws Exception {
        Path incident = root.resolve(PLAYER.toString()).resolve(INCIDENT);

        // The game saved the player without the entry after the rescue.
        NbtCompound data = NbtIo.read(incident.resolve("original").resolve(PLAYER + ".dat"));
        NbtTag setAside = data.remove(KEY);
        Path playerFile = world.resolve(PLAYER + ".dat");
        Files.write(playerFile, NbtIo.write(data, true));

        assertEquals(
                List.of("key." + KEY),
                Restorer.queue(root, PLAYER, INCIDENT, "all").queued());
        IncidentRecorder.Context context = new IncidentRecorder.Context(
                PLAYER,
                "S2Bot",
                world,
                Instant.parse("2026-12-30T12:00:00Z"),
                new Incident.Versions("26.3", "fabric", "0.20.1", "0.2.0"),
                List.of());
        NbtCompound merged = RestoreJoin.prepare(
                        root,
                        context,
                        data,
                        List.of(playerFile),
                        AtomicFiles.sha256(Files.readAllBytes(playerFile)),
                        "fabric:attachments",
                        (item, failure) -> {
                            throw new AssertionError(failure);
                        })
                .orElseThrow()
                .data();
        RestoreJoin.afterJoin(root, PLAYER, RestoreJoin.End.joined());

        assertTrue(setAside != null && setAside.equals(merged.get(KEY)));
        assertEquals(
                EntryStatus.RESTORED,
                IncidentFiles.read(incident).entries().get(0).status());
    }

    private static void copy(Path from, Path to) throws Exception {
        try (Stream<Path> files = Files.walk(from)) {
            for (Path file : files.toList()) {
                Files.copy(file, to.resolve(from.relativize(file).toString()));
            }
        }
    }
}
