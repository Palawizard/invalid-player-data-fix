package fr.palawi.invalidplayerdatafix.mc;

import net.minecraft.network.Connection;

/**
 * Packets a connection keeps back while a player is placed, implemented on {@code Connection} by
 * the band's {@code ConnectionMixin} (ARCHITECTURE.md, Cleanup after a failed placement). The
 * client only gets the packets of a placement that worked: those of a failed one are dropped, so
 * a rescue never sends it a second login packet.
 */
public interface HeldPackets {
    /** From now on, packets sent on this connection wait, in order, until release or drop. */
    void invalidplayerdatafix$hold();

    /** Sends the packets kept back, in order, and stops holding. Does nothing when not holding. */
    void invalidplayerdatafix$release();

    /** Forgets the packets kept back and stops holding. Does nothing when not holding. */
    void invalidplayerdatafix$drop();

    /**
     * Only while the mod is on: next to 0.1.0, the rescue of that version ends the login method
     * before the release of this one, and the client would wait for its packets until it times out.
     */
    static void hold(Connection connection) {
        if (RescueService.active()) {
            ((HeldPackets) connection).invalidplayerdatafix$hold();
        }
    }

    static void release(Connection connection) {
        ((HeldPackets) connection).invalidplayerdatafix$release();
    }

    static void drop(Connection connection) {
        ((HeldPackets) connection).invalidplayerdatafix$drop();
    }
}
