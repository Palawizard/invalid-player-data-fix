package fr.palawi.invalidplayerdatafix.testmod;

import java.io.File;
import java.io.IOException;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The changes {@link SaveMutator} makes, written for how this version saves a player. */
final class SaveEdits {
    private static final Logger LOGGER = LoggerFactory.getLogger("pdrtest");

    private SaveEdits() {}

    static CompoundTag read(File file) throws IOException {
        return NbtIo.readCompressed(file);
    }

    static void write(CompoundTag root, File file) throws IOException {
        NbtIo.writeCompressed(root, file);
    }

    static void renameItem(String playerName, CompoundTag root) {
        for (String container : new String[] {"Inventory", "EnderItems"}) {
            ListTag stacks = root.getList(container, Tag.TAG_COMPOUND);
            for (int i = 0; i < stacks.size(); i++) {
                CompoundTag entry = stacks.getCompound(i);
                renameBrick(playerName, entry, container + " slot " + (entry.getByte("Slot") & 0xff));
            }
        }
    }

    private static void renameBrick(String playerName, CompoundTag stack, String where) {
        if (stack.getString("id").equals("minecraft:brick")) {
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
        ListTag inventory = root.getList("Inventory", Tag.TAG_COMPOUND);
        for (int i = 0; i < inventory.size(); i++) {
            CompoundTag entry = inventory.getCompound(i);
            if (entry.getByte("Slot") == TestModes.INVENTORY_SLOT) {
                CompoundTag item = entry.getCompound("tag")
                        .getCompound("BlockEntityTag")
                        .getList("Items", Tag.TAG_COMPOUND)
                        .getCompound(0);
                String before = item.getString("id");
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
            holder = root.getCompound(TestModes.modDataKey);
            root.put(TestModes.modDataKey, holder);
        } else {
            CompoundTag attachments = root.getCompound(TestModes.FABRIC_ATTACHMENTS);
            attachments.putInt(TestModes.REMOVED_DATA, 42);
            root.put(TestModes.FABRIC_ATTACHMENTS, attachments);
        }
        holder.putInt(TestModes.REMOVED_DATA, 42);
        LOGGER.info("{}added {} to the data of {}", TestModes.LOG_PREFIX, TestModes.REMOVED_DATA, playerName);
    }

    static void reinstallItem() {
        ResourceLocation brick = BuiltInRegistries.ITEM.getKey(Items.BRICK);
        ResourceLocation removed = ResourceLocation.tryParse(TestModes.REMOVED_ITEM);
        ItemReinstaller.alias(
                BuiltInRegistries.ITEM,
                brick,
                removed,
                ResourceKey.create(Registries.ITEM, brick),
                ResourceKey.create(Registries.ITEM, removed));
    }

    static void renameEffects(String playerName, CompoundTag root) {
        ListTag effects = root.getList("ActiveEffects", Tag.TAG_COMPOUND);
        for (int i = 0; i < effects.size(); i++) {
            CompoundTag effect = effects.getCompound(i);
            // 1.20.1 stores the numeric id, and Forge adds its registry name under forge:id.
            effect.putInt("Id", 250);
            if (effect.contains("forge:id", Tag.TAG_STRING)) {
                effect.putString("forge:id", TestModes.REMOVED_EFFECT);
            }
        }
        LOGGER.info(
                "{}renamed {} effect(s) of {} to {} (numeric id 250)",
                TestModes.LOG_PREFIX,
                effects.size(),
                playerName,
                TestModes.REMOVED_EFFECT);
    }

    static void renameVehicle(String playerName, CompoundTag root) {
        if (!root.contains("RootVehicle", Tag.TAG_COMPOUND)) {
            LOGGER.warn("{}{} has no vehicle", TestModes.LOG_PREFIX, playerName);
            return;
        }
        CompoundTag entity = root.getCompound("RootVehicle").getCompound("Entity");
        String before = entity.getString("id");
        entity.putString("id", TestModes.REMOVED_VEHICLE);
        LOGGER.info(
                "{}renamed the vehicle of {} from {} to {}",
                TestModes.LOG_PREFIX,
                playerName,
                before,
                TestModes.REMOVED_VEHICLE);
    }
}
