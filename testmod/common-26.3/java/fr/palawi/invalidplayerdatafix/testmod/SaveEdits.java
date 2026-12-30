package fr.palawi.invalidplayerdatafix.testmod;

import java.io.File;
import java.io.IOException;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Items;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The changes {@link SaveMutator} makes, written for how this version saves a player. */
final class SaveEdits {
    private static final Logger LOGGER = LoggerFactory.getLogger("pdrtest");

    private SaveEdits() {}

    static CompoundTag read(File file) throws IOException {
        return NbtIo.readCompressed(file.toPath(), NbtAccounter.unlimitedHeap());
    }

    static void write(CompoundTag root, File file) throws IOException {
        NbtIo.writeCompressed(root, file.toPath());
    }

    static void renameItem(String playerName, CompoundTag root) {
        for (String container : new String[] {"Inventory", "EnderItems"}) {
            ListTag stacks = root.getListOrEmpty(container);
            for (int i = 0; i < stacks.size(); i++) {
                CompoundTag entry = stacks.getCompoundOrEmpty(i);
                renameBrick(playerName, entry, container + " slot " + (entry.getByteOr("Slot", (byte) -1) & 0xff));
            }
        }
        CompoundTag equipment = root.getCompoundOrEmpty("equipment");
        for (String slot : equipment.keySet()) {
            renameBrick(playerName, equipment.getCompoundOrEmpty(slot), "equipment slot " + slot);
        }
    }

    private static void renameBrick(String playerName, CompoundTag stack, String where) {
        if (stack.getStringOr("id", "").equals("minecraft:brick")) {
            stack.putString("id", TestModes.REMOVED_ITEM);
            LOGGER.info(
                    "{}renamed the bricks in {} of {} to {}",
                    TestModes.LOG_PREFIX,
                    where,
                    playerName,
                    TestModes.REMOVED_ITEM);
        }
    }

    static void renameNestedItem(String playerName, CompoundTag root) {
        ListTag inventory = root.getListOrEmpty("Inventory");
        for (int i = 0; i < inventory.size(); i++) {
            CompoundTag entry = inventory.getCompoundOrEmpty(i);
            if (entry.getByteOr("Slot", (byte) -1) == TestModes.INVENTORY_SLOT) {
                CompoundTag item = entry.getCompoundOrEmpty("components")
                        .getListOrEmpty("minecraft:container")
                        .getCompoundOrEmpty(0)
                        .getCompoundOrEmpty("item");
                String before = item.getStringOr("id", "");
                if (before.isEmpty()) {
                    break;
                }
                item.putString("id", TestModes.REMOVED_ITEM);
                LOGGER.info(
                        "{}renamed the first item inside slot 17 of {} from {} to {}",
                        TestModes.LOG_PREFIX,
                        playerName,
                        before,
                        TestModes.REMOVED_ITEM);
                return;
            }
        }
        LOGGER.warn("{}{} has no container with an item in slot 17", TestModes.LOG_PREFIX, playerName);
    }

    static void addRemovedKey(String playerName, CompoundTag root) {
        CompoundTag holder = root;
        if (!TestModes.modDataKey.isEmpty()) {
            holder = root.getCompoundOrEmpty(TestModes.modDataKey);
            root.put(TestModes.modDataKey, holder);
        } else {
            CompoundTag attachments = root.getCompoundOrEmpty(TestModes.FABRIC_ATTACHMENTS);
            attachments.putInt(TestModes.REMOVED_DATA, 42);
            root.put(TestModes.FABRIC_ATTACHMENTS, attachments);
        }
        holder.putInt(TestModes.REMOVED_DATA, 42);
        LOGGER.info("{}added {} to the data of {}", TestModes.LOG_PREFIX, TestModes.REMOVED_DATA, playerName);
    }

    static void reinstallItem() {
        Identifier brick = BuiltInRegistries.ITEM.getKey(Items.BRICK);
        Identifier removed = Identifier.tryParse(TestModes.REMOVED_ITEM);
        ItemReinstaller.alias(
                BuiltInRegistries.ITEM,
                brick,
                removed,
                ResourceKey.create(Registries.ITEM, brick),
                ResourceKey.create(Registries.ITEM, removed));
    }

    static void renameEffects(String playerName, CompoundTag root) {
        ListTag effects = root.getListOrEmpty("active_effects");
        for (int i = 0; i < effects.size(); i++) {
            effects.getCompoundOrEmpty(i).putString("id", TestModes.REMOVED_EFFECT);
        }
        LOGGER.info(
                "{}renamed {} effect(s) of {} to {}",
                TestModes.LOG_PREFIX,
                effects.size(),
                playerName,
                TestModes.REMOVED_EFFECT);
    }

    static void renameVehicle(String playerName, CompoundTag root) {
        if (root.getCompound("RootVehicle").isEmpty()) {
            LOGGER.warn("{}{} has no vehicle", TestModes.LOG_PREFIX, playerName);
            return;
        }
        CompoundTag entity = root.getCompoundOrEmpty("RootVehicle").getCompoundOrEmpty("Entity");
        String before = entity.getStringOr("id", "");
        entity.putString("id", TestModes.REMOVED_VEHICLE);
        LOGGER.info(
                "{}renamed the vehicle of {} from {} to {}",
                TestModes.LOG_PREFIX,
                playerName,
                before,
                TestModes.REMOVED_VEHICLE);
    }
}
