package fr.palawi.invalidplayerdatafix.fabric;

import fr.palawi.invalidplayerdatafix.core.ModInfo;
import fr.palawi.invalidplayerdatafix.mc.RescueService;
import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class InvalidPlayerDataFixFabric implements ModInitializer {
    private static final Logger LOGGER = LoggerFactory.getLogger(ModInfo.MOD_ID);

    @Override
    public void onInitialize() {
        RescueService.init(new FabricBridge());
        LOGGER.info(ModInfo.loadedLine("fabric", "1.21-1.21.4"));
    }
}
