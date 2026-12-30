package fr.palawi.invalidplayerdatafix.mc;

import com.mojang.authlib.GameProfile;
import fr.palawi.invalidplayerdatafix.core.data.CoreValues;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.level.storage.TagValueOutput;

/** The calls that do the same on every version of the game under another name. */
final class GameCalls {
    private GameCalls() {}

    static String version() {
        return SharedConstants.getCurrentVersion().name();
    }

    static int dataVersion() {
        return SharedConstants.getCurrentVersion().dataVersion().version();
    }

    static UUID id(GameProfile profile) {
        return profile.id();
    }

    static String name(GameProfile profile) {
        return profile.name();
    }

    static int permissionLevel(MinecraftServer server, ServerPlayer player) {
        return server.getProfilePermissions(player.nameAndId()).level().id();
    }

    static boolean itemExists(String id) {
        Identifier location = Identifier.tryParse(id);
        return location != null && BuiltInRegistries.ITEM.getOptional(location).isPresent();
    }

    static boolean entityTypeExists(String id) {
        Identifier location = Identifier.tryParse(id);
        return location != null
                && BuiltInRegistries.ENTITY_TYPE.getOptional(location).isPresent();
    }

    static CompoundTag saved(ServerPlayer player) {
        TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, player.registryAccess());
        player.saveWithoutId(output);
        return output.buildResult();
    }

    static CoreValues.Spawn spawn(MinecraftServer server) {
        LevelData.RespawnData respawn = server.getRespawnData();
        BlockPos pos = respawn.pos();
        return new CoreValues.Spawn(
                pos.getX() + 0.5,
                pos.getY(),
                pos.getZ() + 0.5,
                respawn.dimension().identifier().toString());
    }
}
