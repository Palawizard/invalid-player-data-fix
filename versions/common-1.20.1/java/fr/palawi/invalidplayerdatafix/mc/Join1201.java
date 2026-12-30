package fr.palawi.invalidplayerdatafix.mc;

import com.mojang.authlib.GameProfile;
import fr.palawi.invalidplayerdatafix.core.rescue.RescueTarget;
import net.minecraft.network.Connection;
import net.minecraft.server.MinecraftServer;

/** A join on 1.20.1, from {@code ServerLoginPacketListenerImpl#handleAcceptedLogin}. */
public final class Join1201 extends ServerJoin {
    public Join1201(MinecraftServer server, Connection connection, GameProfile profile) {
        super(server, connection, profile);
    }

    @Override
    public DataSource source() {
        return HostData.source(server, profile);
    }

    @Override
    public RescueTarget attempts(DataSource source) {
        return new AttemptTarget(server, connection, profile, source);
    }
}
