package fr.palawi.invalidplayerdatafix.forge;

import fr.palawi.invalidplayerdatafix.core.ModInfo;
import fr.palawi.invalidplayerdatafix.mc.PlayerLoadingEvent;
import fr.palawi.invalidplayerdatafix.mc.RescueService;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.fml.common.Mod;

@Mod(ModInfo.MOD_ID)
public final class InvalidPlayerDataFixForge {
    public InvalidPlayerDataFixForge() {
        RescueService.init(new ForgeBridge(), "26.3");
        // As PrepareSpawnTask$Ready#spawn: only when the player has saved data.
        PlayerLoadingEvent.set((server, player, hasData) -> {
            if (hasData) {
                ForgeEventFactory.firePlayerLoadingEvent(
                        player,
                        server.getPlayerList().getPlayerIo().getPlayerDataFolder(),
                        player.getUUID().toString());
            }
        });
    }
}
