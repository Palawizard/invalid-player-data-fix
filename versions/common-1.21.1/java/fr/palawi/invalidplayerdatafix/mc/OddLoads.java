package fr.palawi.invalidplayerdatafix.mc;

import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;

/** Looks at each player the game loads for signs that it dropped something (ADR-PDR-015). */
public final class OddLoads {
    private static int problemsBefore;

    private OddLoads() {}

    /** The game is about to load a player; every player is loaded on the server thread. */
    public static void beforeLoad() {
        problemsBefore = DecodeProblems.count();
    }

    public static void afterLoad(ServerPlayer player, Optional<CompoundTag> data) {
        LoadCheck.run(player, () -> data.filter(tag -> odd(player, tag)).map(tag -> new ContainerPlayer(player, tag)));
    }

    private static boolean odd(ServerPlayer player, CompoundTag tag) {
        return DecodeProblems.count() != problemsBefore
                || tag.getList("active_effects", Tag.TAG_COMPOUND).size()
                        > player.getActiveEffects().size()
                || unknownVehicle(tag)
                || DropService.anyOfMissingMod(
                        tag.getAllKeys(),
                        container -> tag.getCompound(container).getAllKeys());
    }

    private static boolean unknownVehicle(CompoundTag tag) {
        CompoundTag entity = tag.getCompound("RootVehicle").getCompound("Entity");
        return entity.contains("id", Tag.TAG_STRING) && !GameCalls.entityTypeExists(entity.getString("id"));
    }
}
