package fr.palawi.invalidplayerdatafix.mc;

import com.mojang.authlib.GameProfile;
import fr.palawi.invalidplayerdatafix.core.data.CoreValues;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** The calls that do the same on every version of the game under another name. */
final class GameCalls {
    private GameCalls() {}

    static String version() {
        return SharedConstants.getCurrentVersion().getName();
    }

    static int dataVersion() {
        return SharedConstants.getCurrentVersion().getDataVersion().getVersion();
    }

    static UUID id(GameProfile profile) {
        return profile.getId();
    }

    static String name(GameProfile profile) {
        return profile.getName();
    }

    static int permissionLevel(MinecraftServer server, ServerPlayer player) {
        return server.getProfilePermissions(player.getGameProfile());
    }

    static boolean itemExists(String id) {
        ResourceLocation location = ResourceLocation.tryParse(id);
        return location != null && BuiltInRegistries.ITEM.getOptional(location).isPresent();
    }

    static boolean entityTypeExists(String id) {
        ResourceLocation location = ResourceLocation.tryParse(id);
        return location != null
                && BuiltInRegistries.ENTITY_TYPE.getOptional(location).isPresent();
    }

    static CompoundTag saved(ServerPlayer player) {
        return player.saveWithoutId(new CompoundTag());
    }

    static CoreValues.Spawn spawn(MinecraftServer server) {
        BlockPos pos = server.overworld().getSharedSpawnPos();
        return new CoreValues.Spawn(
                pos.getX() + 0.5,
                pos.getY(),
                pos.getZ() + 0.5,
                "minecraft:overworld",
                server.levelKeys().stream()
                        .map(key -> key.location().toString())
                        .collect(Collectors.toSet()));
    }
}
