package fr.palawi.invalidplayerdatafix.core.io;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

class FormerNameTest {
    private static final byte[] SAVED = {1, 2, 3};

    @TempDir
    Path world;

    private Path current;
    private Path former;

    @BeforeEach
    void paths() {
        current = world.resolve("invalidplayerdatafix");
        former = world.resolve(FormerName.MOD_ID);
    }

    @Test
    void nothingToTakeOver() {
        FormerName.Choice choice = FormerName.takeOver(current, former);

        assertEquals(current, choice.path());
        assertTrue(choice.moved().isEmpty());
        assertTrue(choice.problem().isEmpty());
        assertFalse(Files.exists(current), "a world without incidents gets no folder");
    }

    @Test
    void theWholeFolderMoves() throws IOException {
        write(former.resolve("player/20261207-120000/original/player.dat"), SAVED);

        FormerName.Choice choice = FormerName.takeOver(current, former);

        assertEquals(current, choice.path());
        assertTrue(choice.moved().orElseThrow().contains(former.toString()));
        assertTrue(choice.problem().isEmpty());
        assertFalse(Files.exists(former));
        assertArrayEquals(SAVED, Files.readAllBytes(current.resolve("player/20261207-120000/original/player.dat")));
    }

    @Test
    void aSecondStartHasNothingLeftToDo() throws IOException {
        write(former.resolve("report.json"), SAVED);
        FormerName.takeOver(current, former);

        FormerName.Choice again = FormerName.takeOver(current, former);

        assertEquals(current, again.path());
        assertTrue(again.moved().isEmpty());
        assertTrue(again.problem().isEmpty());
    }

    @Test
    void nothingIsMergedOrOverwrittenWhenBothExist() throws IOException {
        write(former.resolve("report.json"), SAVED);
        write(current.resolve("report.json"), new byte[] {9});

        FormerName.Choice choice = FormerName.takeOver(current, former);

        assertEquals(current, choice.path());
        assertTrue(choice.moved().isEmpty());
        assertTrue(choice.problem().orElseThrow().contains("not read"));
        assertArrayEquals(SAVED, Files.readAllBytes(former.resolve("report.json")));
        assertArrayEquals(new byte[] {9}, Files.readAllBytes(current.resolve("report.json")));
    }

    @Test
    void theFormerPathStaysInUseWhenItCannotMove() throws IOException {
        write(former.resolve("report.json"), SAVED);
        Path unreachable = world.resolve("missing/invalidplayerdatafix");

        FormerName.Choice choice = FormerName.takeOver(unreachable, former);

        assertEquals(former, choice.path());
        assertTrue(choice.moved().isEmpty());
        assertTrue(choice.problem().orElseThrow().contains("could not move"));
        assertArrayEquals(SAVED, Files.readAllBytes(former.resolve("report.json")));
        assertFalse(Files.exists(unreachable));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    void aDiskErrorIsNotTakenForAnAbsentFolder() throws IOException {
        // Looking below a regular file is an error on Linux and macOS, and "no such file" on Windows.
        write(world.resolve("file"), SAVED);
        Path unreadable = world.resolve("file/" + FormerName.MOD_ID);

        FormerName.Choice choice = FormerName.takeOver(current, unreadable);

        assertEquals(unreadable, choice.path());
        assertTrue(choice.problem().orElseThrow().contains("until the next start"));

        write(current.resolve("report.json"), SAVED);
        assertEquals(current, FormerName.takeOver(current, unreadable).path(), "the new folder is in use already");
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    void theNewFolderStaysInUseWhenTheDiskDoesNotAnswerForIt() throws IOException {
        write(world.resolve("file"), SAVED);
        write(former.resolve("report.json"), SAVED);
        Path unreadable = world.resolve("file/invalidplayerdatafix");

        FormerName.Choice choice = FormerName.takeOver(unreadable, former);

        assertEquals(unreadable, choice.path());
        assertTrue(choice.problem().orElseThrow().contains("is not read"));
        assertArrayEquals(SAVED, Files.readAllBytes(former.resolve("report.json")));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    void aLinkToADiskThatIsNotMountedMovesAsALink() throws IOException {
        Path target = world.resolve("unmounted/incidents");
        Files.createSymbolicLink(former, target);

        FormerName.Choice choice = FormerName.takeOver(current, former);

        assertEquals(current, choice.path());
        assertTrue(choice.moved().isPresent());
        assertEquals(target, Files.readSymbolicLink(current));
    }

    private static void write(Path file, byte[] content) throws IOException {
        Files.createDirectories(file.getParent());
        Files.write(file, content);
    }
}
