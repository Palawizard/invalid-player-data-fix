package fr.palawi.invalidplayerdatafix.mc;

import fr.palawi.invalidplayerdatafix.core.data.Slots;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.Container;

/** Looks at each player the game loads for signs that it dropped something (ADR-PDR-015). */
public final class OddLoads {
    private OddLoads() {}

    /** @param data the tag the game read, before its data fixes; the host's is already fixed */
    public static void afterLoad(ServerPlayer player, Optional<CompoundTag> data) {
        LoadCheck.run(
                player,
                () -> data.filter(tag -> odd(player, tag)).map(tag -> new ContainerPlayer(player, fixed(player, tag))));
    }

    private static boolean odd(ServerPlayer player, CompoundTag tag) {
        return emptySlot(tag.getList("Inventory", Tag.TAG_COMPOUND), player.getInventory())
                || emptySlot(tag.getList("EnderItems", Tag.TAG_COMPOUND), player.getEnderChestInventory())
                || tag.getList("ActiveEffects", Tag.TAG_COMPOUND).size()
                        > player.getActiveEffects().size()
                || unknownVehicle(tag)
                || DropService.anyOfMissingMod(
                        tag.getAllKeys(),
                        container -> tag.getCompound(container).getAllKeys());
    }

    /** The data fills a slot that is empty: the game says nothing when it drops a stack on 1.20.1. */
    private static boolean emptySlot(ListTag stacks, Container container) {
        for (int i = 0; i < stacks.size(); i++) {
            int index = Slots.containerIndex(stacks.getCompound(i).getByte("Slot") & 0xff);
            if (index < container.getContainerSize() && container.getItem(index).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private static boolean unknownVehicle(CompoundTag tag) {
        CompoundTag entity = tag.getCompound("RootVehicle").getCompound("Entity");
        return entity.contains("id", Tag.TAG_STRING) && !GameCalls.entityTypeExists(entity.getString("id"));
    }

    /** The same fixes as {@code PlayerDataStorage#load}, which applies the fixed tag but returns the read one. */
    private static CompoundTag fixed(ServerPlayer player, CompoundTag tag) {
        if (tag == player.server.getWorldData().getLoadedPlayerTag()) {
            return tag;
        }
        return DataFixTypes.PLAYER.updateToCurrentVersion(
                player.server.getFixerUpper(), tag, NbtUtils.getDataVersion(tag, -1));
    }
}
