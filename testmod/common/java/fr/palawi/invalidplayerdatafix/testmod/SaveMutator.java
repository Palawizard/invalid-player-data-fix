package fr.palawi.invalidplayerdatafix.testmod;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import net.minecraft.nbt.CompoundTag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Runs right after the game wrote a player file. The game writes real data first (an item, an
 * effect, a vehicle given through commands), then this only renames ids to a mod that is not
 * installed, which is what removing that mod does to a save.
 */
public final class SaveMutator {
    private static final Logger LOGGER = LoggerFactory.getLogger("pdrtest");

    private SaveMutator() {}

    public static void afterSave(String playerName, File playerDir, String uuid) {
        File file = new File(playerDir, uuid + ".dat");
        try {
            boolean rename = TestModes.has(playerName, TestModes.RENAME_ITEM)
                    || TestModes.has(playerName, TestModes.RENAME_EFFECT)
                    || TestModes.has(playerName, TestModes.RENAME_VEHICLE)
                    || TestModes.has(playerName, TestModes.RENAME_NESTED_ITEM)
                    || TestModes.has(playerName, TestModes.REMOVED_KEY);
            if (rename) {
                CompoundTag root = SaveEdits.read(file);
                if (TestModes.has(playerName, TestModes.RENAME_ITEM)) {
                    SaveEdits.renameItem(playerName, root);
                }
                if (TestModes.has(playerName, TestModes.RENAME_EFFECT)) {
                    SaveEdits.renameEffects(playerName, root);
                }
                if (TestModes.has(playerName, TestModes.RENAME_VEHICLE)) {
                    SaveEdits.renameVehicle(playerName, root);
                }
                if (TestModes.has(playerName, TestModes.RENAME_NESTED_ITEM)) {
                    SaveEdits.renameNestedItem(playerName, root);
                }
                if (TestModes.has(playerName, TestModes.REMOVED_KEY)) {
                    SaveEdits.addRemovedKey(playerName, root);
                }
                SaveEdits.write(root, file);
            }
            if (TestModes.has(playerName, TestModes.TRUNCATE) || TestModes.has(playerName, TestModes.TRUNCATE_BOTH)) {
                truncate(playerName, file);
            }
            if (TestModes.has(playerName, TestModes.TRUNCATE_BOTH)) {
                truncate(playerName, new File(playerDir, uuid + ".dat_old"));
            }
        } catch (IOException e) {
            throw new IllegalStateException("pdrtest: cannot change " + file, e);
        }
        if (TestModes.has(playerName, TestModes.REINSTALL_ITEM)) {
            SaveEdits.reinstallItem();
        }
    }

    private static void truncate(String playerName, File file) throws IOException {
        try (RandomAccessFile handle = new RandomAccessFile(file, "rw")) {
            long size = handle.length();
            handle.setLength(size / 2);
            LOGGER.info(
                    "{}truncated {} of {} from {} to {} bytes",
                    TestModes.LOG_PREFIX,
                    file.getName(),
                    playerName,
                    size,
                    size / 2);
        }
    }
}
