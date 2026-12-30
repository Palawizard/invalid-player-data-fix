package fr.palawi.invalidplayerdatafix.mc;

import com.mojang.authlib.GameProfile;
import fr.palawi.invalidplayerdatafix.core.nbt.NbtCompound;
import fr.palawi.invalidplayerdatafix.core.rescue.RescueTarget;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.config.PrepareSpawnTask;
import net.minecraft.server.players.NameAndId;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.TagValueInput;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A join on 26.3, from {@code ServerConfigurationPacketListenerImpl#handleConfigurationFinished}.
 * A placement attempt calls {@code PrepareSpawnTask#spawnPlayer} again: the task stays ready after
 * a spawn, so the spawn chosen in configuration is reused, and each call builds a new player and
 * reads the data file again (ADR-PDR-005). The host's data is a player file too on this version.
 */
public final class Join263 extends ServerJoin {
    private static final Logger LOGGER = LoggerFactory.getLogger(Join263.class);

    private final ClientInformation clientInformation;
    private final Supplier<CommonListenerCookie> cookie;
    private final Supplier<PrepareSpawnTask> spawnTask;

    public Join263(
            MinecraftServer server,
            Connection connection,
            GameProfile profile,
            ClientInformation clientInformation,
            Supplier<CommonListenerCookie> cookie,
            Supplier<PrepareSpawnTask> spawnTask) {
        super(server, connection, profile);
        this.clientInformation = clientInformation;
        this.cookie = cookie;
        this.spawnTask = spawnTask;
    }

    @Override
    public DataSource source() {
        return source(server, new NameAndId(profile));
    }

    /** Where 26.3 reads a player's data: the player file, which is also the host's. */
    public static DataSource source(MinecraftServer server, NameAndId player) {
        UUID owner = server.getWorldData().getSinglePlayerUUID();
        UUID file = server.isSingleplayerOwner(player) && owner != null ? owner : player.id();
        return new DataSource.PlayerFile(
                server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(file + ".dat"));
    }

    @Override
    public RescueTarget attempts(DataSource source) {
        return new RescueTarget() {
            @Override
            public void loadOnly(NbtCompound data) {
                source.write(data);
                ServerPlayer player = new ServerPlayer(server, server.overworld(), profile, clientInformation);
                try (ProblemReporter.ScopedCollector reporter =
                        new ProblemReporter.ScopedCollector(player.problemPath(), LOGGER)) {
                    Optional<CompoundTag> tag = server.getPlayerList().loadPlayerData(new NameAndId(profile));
                    tag.map(t -> TagValueInput.create(reporter, server.registryAccess(), t))
                            .ifPresent(player::load);
                    PlayerLoadingEvent.fire(server, player, tag.isPresent());
                }
            }

            @Override
            public void place(NbtCompound data) {
                source.write(data);
                InboundReset.beforePlacement(connection);
                HeldPackets.hold(connection);
                try {
                    spawnTask.get().spawnPlayer(connection, cookie.get());
                    // A packet the game sends can still throw here, as it would inside the placement.
                    HeldPackets.release(connection);
                } catch (Exception | LinkageError e) {
                    discardHalfPlaced();
                    throw e;
                }
            }
        };
    }
}
