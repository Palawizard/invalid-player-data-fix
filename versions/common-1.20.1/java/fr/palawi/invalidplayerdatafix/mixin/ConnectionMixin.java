package fr.palawi.invalidplayerdatafix.mixin;

import fr.palawi.invalidplayerdatafix.core.net.PacketHold;
import fr.palawi.invalidplayerdatafix.mc.HeldPackets;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundDisconnectPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps back the packets of a placement until it worked ({@link PacketHold}, HeldPackets).
 * Every packet goes through {@code send(Packet, PacketSendListener)}.
 */
@Mixin(Connection.class)
abstract class ConnectionMixin implements HeldPackets {
    @Unique
    private final PacketHold invalidplayerdatafix$hold = new PacketHold();

    @Shadow
    public abstract void send(Packet<?> packet, PacketSendListener listener);

    @Inject(
            method = "send(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketSendListener;)V",
            at = @At("HEAD"),
            cancellable = true)
    private void invalidplayerdatafix$keepBack(Packet<?> packet, PacketSendListener listener, CallbackInfo ci) {
        if (invalidplayerdatafix$hold.holding()
                && invalidplayerdatafix$hold.keep(
                        () -> send(packet, listener), packet instanceof ClientboundDisconnectPacket)) {
            ci.cancel();
        }
    }

    @Override
    public void invalidplayerdatafix$hold() {
        invalidplayerdatafix$hold.hold();
    }

    @Override
    public void invalidplayerdatafix$release() {
        invalidplayerdatafix$hold.release();
    }

    @Override
    public void invalidplayerdatafix$drop() {
        invalidplayerdatafix$hold.drop();
    }
}
