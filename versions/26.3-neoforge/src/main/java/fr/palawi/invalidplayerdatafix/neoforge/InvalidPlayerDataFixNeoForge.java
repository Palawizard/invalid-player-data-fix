package fr.palawi.invalidplayerdatafix.neoforge;

import fr.palawi.invalidplayerdatafix.core.ModInfo;
import fr.palawi.invalidplayerdatafix.mc.PlayerLoadingEvent;
import fr.palawi.invalidplayerdatafix.mc.RescueService;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.EventHooks;

@Mod(ModInfo.MOD_ID)
public final class InvalidPlayerDataFixNeoForge {
    public InvalidPlayerDataFixNeoForge() {
        RescueService.init(new NeoForgeBridge(), "26.3");
        // As PrepareSpawnTask$Ready#spawn: with or without saved data.
        PlayerLoadingEvent.set((server, player, hasData) ->
                EventHooks.firePlayerLoadingEvent(player, server.getPlayerList(), player.getStringUUID()));
    }
}
