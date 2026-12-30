package fr.palawi.invalidplayerdatafix.core.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

class RescueConfigTest {
    @TempDir
    Path dir;

    @Test
    void missingFileIsCreatedWithTheDefaultsOfTheSpec() throws Exception {
        Path file = dir.resolve("invalidplayerdatafix.json");
        RescueConfig.Loaded loaded = RescueConfig.load(file);

        assertTrue(loaded.warnings().isEmpty());
        RescueConfig config = loaded.config();
        assertTrue(config.enabled());
        assertTrue(config.notifyPlayer());
        assertTrue(config.notifyOperators());
        assertEquals(3, config.commandPermissionLevel());
        assertEquals(20, config.maxIncidentsPerPlayer());
        assertTrue(config.useDatOldFallback());
        assertTrue(config.rescuePlacementFailures());
        assertEquals(3, config.recurringThreshold());
        assertFalse(config.logFullStackTraces());
        JsonObject written = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        assertEquals(9, written.size());
        assertEquals(20, written.get("maxIncidentsPerPlayer").getAsInt());
    }

    @Test
    void unknownKeysAreKeptAndMissingKeysAdded() throws Exception {
        Path file = dir.resolve("invalidplayerdatafix.json");
        Files.writeString(file, "{\"enabled\": false, \"futureOption\": \"kept\"}", StandardCharsets.UTF_8);

        RescueConfig config = RescueConfig.load(file).config();

        assertFalse(config.enabled());
        JsonObject written = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        assertEquals("kept", written.get("futureOption").getAsString());
        assertFalse(written.get("enabled").getAsBoolean());
        assertTrue(written.has("recurringThreshold"));
    }

    @Test
    void wrongTypesAndRangesFallBackToTheDefaultWithAWarning() throws Exception {
        Path file = dir.resolve("invalidplayerdatafix.json");
        Files.writeString(
                file,
                "{\"enabled\": \"yes\", \"commandPermissionLevel\": 7, \"maxIncidentsPerPlayer\": 2.5}",
                StandardCharsets.UTF_8);

        RescueConfig.Loaded loaded = RescueConfig.load(file);

        assertTrue(loaded.config().enabled());
        assertEquals(3, loaded.config().commandPermissionLevel());
        assertEquals(20, loaded.config().maxIncidentsPerPlayer());
        assertEquals(3, loaded.warnings().size());
    }

    @Test
    void invalidJsonIsLeftAsItIs() throws Exception {
        Path file = dir.resolve("invalidplayerdatafix.json");
        Files.writeString(file, "{\"enabled\": fals", StandardCharsets.UTF_8);

        RescueConfig.Loaded loaded = RescueConfig.load(file);

        assertEquals(RescueConfig.DEFAULTS, loaded.config());
        assertEquals(1, loaded.warnings().size());
        assertEquals("{\"enabled\": fals", Files.readString(file));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    void aLinkToAMissingFileIsNotReplacedByTheDefaults() throws Exception {
        Path target = dir.resolve("unmounted/invalidplayerdatafix.json");
        Path link = Files.createSymbolicLink(dir.resolve("invalidplayerdatafix.json"), target);

        RescueConfig.Loaded loaded = RescueConfig.load(link);

        assertEquals(RescueConfig.DEFAULTS, loaded.config());
        assertEquals(1, loaded.warnings().size());
        assertTrue(loaded.warnings().get(0).contains("using the defaults"));
        assertEquals(target, Files.readSymbolicLink(link));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    void aDiskErrorIsNotTakenForAMissingFile() throws Exception {
        // Looking below a regular file is an error on Linux and macOS, and "no such file" on Windows.
        Files.writeString(dir.resolve("file"), "", StandardCharsets.UTF_8);

        RescueConfig.Loaded loaded = RescueConfig.load(dir.resolve("file/invalidplayerdatafix.json"));

        assertEquals(RescueConfig.DEFAULTS, loaded.config());
        assertEquals(1, loaded.warnings().size());
        assertTrue(loaded.warnings().get(0).startsWith("cannot read"));
    }

    @Test
    void theFileOf010IsTakenOverWithItsValues() throws Exception {
        Path former = dir.resolve("playerdatarescue.json");
        Files.writeString(former, "{\"enabled\": false, \"maxIncidentsPerPlayer\": 7}", StandardCharsets.UTF_8);

        RescueConfig.Loaded loaded = RescueConfig.open(dir);

        assertFalse(loaded.config().enabled());
        assertEquals(7, loaded.config().maxIncidentsPerPlayer());
        assertTrue(loaded.moved().isPresent());
        assertTrue(loaded.warnings().isEmpty());
        assertFalse(Files.exists(former));
        assertTrue(Files.exists(dir.resolve("invalidplayerdatafix.json")));
    }

    @Test
    void theFileOf010IsNotReadWhenBothExist() throws Exception {
        Files.writeString(dir.resolve("playerdatarescue.json"), "{\"enabled\": false}", StandardCharsets.UTF_8);
        Files.writeString(dir.resolve("invalidplayerdatafix.json"), "{\"enabled\": true}", StandardCharsets.UTF_8);

        RescueConfig.Loaded loaded = RescueConfig.open(dir);

        assertTrue(loaded.config().enabled());
        assertEquals(1, loaded.warnings().size());
        assertEquals("{\"enabled\": false}", Files.readString(dir.resolve("playerdatarescue.json")));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    void theFileOf010IsReadWhereItIsWhenItCannotMove() throws Exception {
        Path former = dir.resolve("playerdatarescue.json");
        Files.writeString(former, "{\"maxIncidentsPerPlayer\": 7}", StandardCharsets.UTF_8);
        Set<PosixFilePermission> writable = Files.getPosixFilePermissions(dir);
        Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString("r-xr-xr-x"));
        RescueConfig.Loaded loaded;
        try {
            loaded = RescueConfig.open(dir);
        } finally {
            Files.setPosixFilePermissions(dir, writable);
        }

        assertEquals(7, loaded.config().maxIncidentsPerPlayer());
        assertTrue(loaded.moved().isEmpty());
        assertTrue(loaded.warnings().get(0).contains("could not move"));
        assertFalse(Files.exists(dir.resolve("invalidplayerdatafix.json")));
    }
}
