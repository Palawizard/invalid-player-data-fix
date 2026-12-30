package fr.palawi.invalidplayerdatafix.mc;

import com.mojang.authlib.GameProfile;
import com.mojang.serialization.Dynamic;
import fr.palawi.invalidplayerdatafix.core.ModInfo;
import fr.palawi.invalidplayerdatafix.core.data.CoreValues;
import fr.palawi.invalidplayerdatafix.core.incident.Incident;
import fr.palawi.invalidplayerdatafix.core.nbt.NbtCompound;
import fr.palawi.invalidplayerdatafix.core.recurring.RecurringIssues;
import fr.palawi.invalidplayerdatafix.mixin.PlayerListAccess;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** What a join does the same way on every version, once the server and the connection are known. */
abstract class ServerJoin implements GameJoin {
    private static final Logger LOGGER = LoggerFactory.getLogger(ModInfo.MOD_ID);

    protected final MinecraftServer server;
    protected final Connection connection;
    protected final GameProfile profile;

    ServerJoin(MinecraftServer server, Connection connection, GameProfile profile) {
        this.server = server;
        this.connection = connection;
        this.profile = profile;
    }

    @Override
    public final Object server() {
        return server;
    }

    @Override
    public final UUID id() {
        return GameCalls.id(profile);
    }

    @Override
    public final String name() {
        return GameCalls.name(profile);
    }

    @Override
    public final Path worldDirectory() {
        return server.getWorldPath(LevelResource.ROOT);
    }

    @Override
    public final String minecraftVersion() {
        return GameCalls.version();
    }

    @Override
    public final CoreValues.Spawn spawn() {
        return GameCalls.spawn(server);
    }

    @Override
    public final void discardHalfPlaced() {
        ServerPlayer half = server.getPlayerList().getPlayer(id());
        if (half != null) {
            discard(server.getPlayerList(), half);
        }
        HeldPackets.drop(connection);
    }

    /** Removes a half-placed player as the game does when a player leaves, without saving it. */
    static void discard(PlayerList players, ServerPlayer player) {
        RescueService.markFailed(player);
        if (players.getPlayers().contains(player)) {
            players.remove(player);
        }
    }

    @Override
    public final boolean placed() {
        return server.getPlayerList().getPlayer(id()) != null;
    }

    @Override
    public final void save() {
        ServerPlayer player = server.getPlayerList().getPlayer(id());
        if (player != null) {
            ((PlayerListAccess) server.getPlayerList()).invalidplayerdatafix$save(player);
        }
    }

    @Override
    public final void tellPlayer(Incident incident) {
        ServerPlayer player = server.getPlayerList().getPlayer(id());
        if (player != null) {
            player.sendSystemMessage(Notices.forPlayer(incident));
        }
    }

    @Override
    public final void tellRestored(int entries) {
        ServerPlayer player = server.getPlayerList().getPlayer(id());
        if (player != null) {
            player.sendSystemMessage(Notices.restored(entries));
        }
    }

    @Override
    public final DropAtFeet dropAtFeet(NbtCompound stack, Optional<Integer> dataVersion) {
        ServerPlayer player = server.getPlayerList().getPlayer(id());
        if (player == null) {
            return DropAtFeet.UNREAD;
        }
        ItemStack item;
        try {
            int current = GameCalls.dataVersion();
            Tag tag = server.getFixerUpper()
                    .update(
                            References.ITEM_STACK,
                            new Dynamic<>(NbtOps.INSTANCE, (Tag) GameNbt.toGame(stack)),
                            dataVersion.orElse(current),
                            current)
                    .getValue();
            item = SavedParts.whole(player, tag);
        } catch (RuntimeException | LinkageError e) {
            LOGGER.error("[{}] the game failed to read a restored stack", ModInfo.MOD_ID, e);
            return DropAtFeet.UNREAD;
        }
        if (item.isEmpty()) {
            return DropAtFeet.UNREAD;
        }
        ItemEntity entity = new ItemEntity(player.level(), player.getX(), player.getY(), player.getZ(), item);
        entity.setNoPickUpDelay();
        return player.level().addFreshEntity(entity) ? DropAtFeet.DROPPED : DropAtFeet.REFUSED;
    }

    @Override
    public final void tellOperators(Incident incident, String folder, int permissionLevel) {
        for (ServerPlayer operator : server.getPlayerList().getPlayers()) {
            if (!operator.getUUID().equals(id()) && GameCalls.permissionLevel(server, operator) >= permissionLevel) {
                sendTo(operator, () -> Notices.forOperators(incident, folder));
            }
        }
    }

    @Override
    public final int tellOperatorsRecurring(RecurringIssues.Issue issue, String file, int permissionLevel) {
        int told = 0;
        for (ServerPlayer operator : server.getPlayerList().getPlayers()) {
            if (!operator.getUUID().equals(id())
                    && GameCalls.permissionLevel(server, operator) >= permissionLevel
                    && sendTo(operator, () -> Notices.recurring(issue, file))) {
                told++;
            }
        }
        return told;
    }

    /** One operator the game cannot reach must not keep the message from the next ones. */
    private boolean sendTo(ServerPlayer operator, Supplier<Component> message) {
        return RescueService.send(
                this,
                "the message to " + operator.getScoreboardName(),
                () -> operator.sendSystemMessage(message.get()));
    }
}
