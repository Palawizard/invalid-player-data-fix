package fr.palawi.invalidplayerdatafix.mc;

import fr.palawi.invalidplayerdatafix.core.data.Section;
import fr.palawi.invalidplayerdatafix.core.data.Unit;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/** Looks at each player the game loads for signs that it dropped something (ADR-PDR-015). */
public final class OddLoads {
    private static @Nullable Read lastRead;

    private record Read(UUID id, CompoundTag tag, int problemsBefore) {}

    private OddLoads() {}

    /**
     * The game read the data of this player. The read that matters is the one of {@code
     * PrepareSpawnTask$Ready#spawn}, right before the player is loaded and placed on the server
     * thread; the earlier one of the configuration phase is replaced by it.
     */
    public static void read(MinecraftServer server, UUID id, Optional<CompoundTag> data) {
        if (server.isSameThread()) {
            lastRead =
                    data.map(tag -> new Read(id, tag, DecodeProblems.count())).orElse(null);
        }
    }

    /** The player is loaded, and about to be placed. */
    public static void loaded(ServerPlayer player) {
        Read read = lastRead;
        lastRead = null;
        LoadCheck.run(
                player,
                () -> Optional.ofNullable(read)
                        .filter(r -> r.id().equals(player.getUUID()) && odd(player, r))
                        .map(r -> new Loaded(player, r.tag())));
    }

    private static boolean odd(ServerPlayer player, Read read) {
        CompoundTag tag = read.tag();
        return DecodeProblems.count() != read.problemsBefore()
                || tag.getListOrEmpty("active_effects").size()
                        > player.getActiveEffects().size()
                || unknownVehicle(tag)
                || DropService.anyOfMissingMod(
                        tag.keySet(),
                        container -> tag.getCompoundOrEmpty(container).keySet());
    }

    private static boolean unknownVehicle(CompoundTag tag) {
        return tag.getCompoundOrEmpty("RootVehicle")
                .getCompoundOrEmpty("Entity")
                .getString("id")
                .filter(id -> !GameCalls.entityTypeExists(id))
                .isPresent();
    }

    /** The armor and the offhand are saved under the name of their slot, apart from the inventory. */
    private static final class Loaded extends ContainerPlayer {
        private final Map<EquipmentSlot, ItemStack> equipment = new EnumMap<>(EquipmentSlot.class);

        Loaded(ServerPlayer player, CompoundTag tag) {
            super(player, tag, Inventory.INVENTORY_SIZE);
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                equipment.put(slot, player.getItemBySlot(slot));
            }
        }

        @Override
        protected Optional<ItemStack> loaded(Unit unit) {
            return unit.section() == Section.EQUIPMENT ? slot(unit).map(equipment::get) : super.loaded(unit);
        }

        @Override
        protected ItemStack current(Unit unit) {
            return unit.section() == Section.EQUIPMENT
                    ? player.getItemBySlot(slot(unit).orElseThrow())
                    : super.current(unit);
        }

        @Override
        public void clearSlot(Unit unit) {
            if (unit.section() == Section.EQUIPMENT) {
                player.setItemSlot(slot(unit).orElseThrow(), ItemStack.EMPTY);
            } else {
                super.clearSlot(unit);
            }
        }

        private static Optional<EquipmentSlot> slot(Unit unit) {
            String name = unit.slot().orElseThrow();
            return Arrays.stream(EquipmentSlot.values())
                    .filter(slot -> slot.getSerializedName().equals(name))
                    .findFirst();
        }
    }
}
