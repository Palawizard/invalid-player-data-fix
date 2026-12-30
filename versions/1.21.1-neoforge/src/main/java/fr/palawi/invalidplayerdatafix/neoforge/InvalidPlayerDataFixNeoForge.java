package fr.palawi.invalidplayerdatafix.neoforge;

import fr.palawi.invalidplayerdatafix.core.ModInfo;
import fr.palawi.invalidplayerdatafix.mc.RescueService;
import net.neoforged.fml.common.Mod;

@Mod(ModInfo.MOD_ID)
public final class InvalidPlayerDataFixNeoForge {
    public InvalidPlayerDataFixNeoForge() {
        RescueService.init(new NeoForgeBridge(), "1.21-1.21.4");
    }
}
