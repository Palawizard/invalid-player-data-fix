package fr.palawi.invalidplayerdatafix.forge;

import fr.palawi.invalidplayerdatafix.core.ModInfo;
import fr.palawi.invalidplayerdatafix.mc.RescueService;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(ModInfo.MOD_ID)
public final class InvalidPlayerDataFixForge {
    private static final Logger LOGGER = LoggerFactory.getLogger(ModInfo.MOD_ID);

    public InvalidPlayerDataFixForge() {
        RescueService.init(new ForgeBridge());
        LOGGER.info(ModInfo.loadedLine("forge", "1.21-1.21.4"));
    }
}
