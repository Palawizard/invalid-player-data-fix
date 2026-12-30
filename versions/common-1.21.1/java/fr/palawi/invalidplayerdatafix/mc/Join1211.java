package fr.palawi.invalidplayerdatafix.mc;

import com.mojang.authlib.GameProfile;
import fr.palawi.invalidplayerdatafix.core.nbt.NbtCompound;
import fr.palawi.invalidplayerdatafix.core.rescue.RescueTarget;
import java.util.function.Supplier;
import net.minecraft.network.Connection;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.players.PlayerList;

/**
 * A join on 1.21.1, from {@code ServerConfigurationPacketListenerImpl#handleConfigurationFinished}.
 * Each attempt builds its player with {@code PlayerList#getPlayerForLogin}, which on this version
 * only calls the constructor (ADR-PDR-005), and places it with a cookie made by the listener.
 */
public final class Join1211 extends ServerJoin {
    private final ClientInformation clientInformation;
    private final Supplier<CommonListenerCookie> cookie;

    public Join1211(
            MinecraftServer server,
            Connection connection,
            GameProfile profile,
            ClientInformation clientInformation,
            Supplier<CommonListenerCookie> cookie) {
        super(server, connection, profile);
        this.clientInformation = clientInformation;
        this.cookie = cookie;
    }

    @Override
    public DataSource source() {
        return HostData.source(server, profile);
    }

    @Override
    public RescueTarget attempts(DataSource source) {
        return new RescueTarget() {
            @Override
            public void loadOnly(NbtCompound data) {
                source.write(data);
                server.getPlayerList().load(server.getPlayerList().getPlayerForLogin(profile, clientInformation));
            }

            @Override
            public void place(NbtCompound data) {
                source.write(data);
                InboundReset.beforePlacement(connection);
                PlayerList players = server.getPlayerList();
                ServerPlayer player = players.getPlayerForLogin(profile, clientInformation);
                HeldPackets.hold(connection);
                try {
                    players.placeNewPlayer(connection, player, cookie.get());
                    // A packet the game sends can still throw here, as it would inside the placement.
                    HeldPackets.release(connection);
                } catch (Exception | LinkageError e) {
                    discard(players, player);
                    HeldPackets.drop(connection);
                    throw e;
                }
            }
        };
    }
}
