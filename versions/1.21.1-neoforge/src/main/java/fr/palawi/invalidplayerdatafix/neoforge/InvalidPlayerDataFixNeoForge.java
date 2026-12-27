package fr.palawi.invalidplayerdatafix.neoforge;

import fr.palawi.invalidplayerdatafix.core.ModInfo;
import fr.palawi.invalidplayerdatafix.mc.RescueService;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(ModInfo.MOD_ID)
public final class InvalidPlayerDataFixNeoForge {
    private static final Logger LOGGER = LoggerFactory.getLogger(ModInfo.MOD_ID);

    public InvalidPlayerDataFixNeoForge() {
        RescueService.init(new NeoForgeBridge());
        LOGGER.info(ModInfo.loadedLine("neoforge", "1.21-1.21.4"));
    }
}
