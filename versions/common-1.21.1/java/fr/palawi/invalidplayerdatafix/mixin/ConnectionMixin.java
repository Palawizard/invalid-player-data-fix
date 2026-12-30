package fr.palawi.invalidplayerdatafix.mixin;

import fr.palawi.invalidplayerdatafix.core.net.PacketHold;
import fr.palawi.invalidplayerdatafix.mc.HeldPackets;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps back the packets of a placement until it worked ({@link PacketHold}, HeldPackets).
 * Every packet goes through {@code send(Packet, PacketSendListener, boolean)}.
 */
@Mixin(Connection.class)
abstract class ConnectionMixin implements HeldPackets {
    @Unique
    private final PacketHold invalidplayerdatafix$hold = new PacketHold();

    @Shadow
    public abstract void send(Packet<?> packet, PacketSendListener listener, boolean flush);

    @Shadow
    public abstract void flushChannel();

    @Inject(
            method = "send(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketSendListener;Z)V",
            at = @At("HEAD"),
            cancellable = true)
    private void invalidplayerdatafix$keepBack(
            Packet<?> packet, PacketSendListener listener, boolean flush, CallbackInfo ci) {
        if (invalidplayerdatafix$hold.holding()
                && invalidplayerdatafix$hold.keep(
                        () -> send(packet, listener, flush), packet instanceof ClientboundDisconnectPacket)) {
            ci.cancel();
        }
    }

    @Override
    public void invalidplayerdatafix$hold() {
        invalidplayerdatafix$hold.hold();
    }

    @Override
    public void invalidplayerdatafix$release() {
        if (invalidplayerdatafix$hold.release()) {
            flushChannel();
        }
    }

    @Override
    public void invalidplayerdatafix$drop() {
        invalidplayerdatafix$hold.drop();
    }
}
