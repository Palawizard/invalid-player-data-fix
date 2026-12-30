package fr.palawi.invalidplayerdatafix.fabric;

import fr.palawi.invalidplayerdatafix.mc.RescueService;
import net.fabricmc.api.ModInitializer;

public final class InvalidPlayerDataFixFabric implements ModInitializer {
    @Override
    public void onInitialize() {
        RescueService.init(new FabricBridge(), "1.20-1.20.1");
    }
}
