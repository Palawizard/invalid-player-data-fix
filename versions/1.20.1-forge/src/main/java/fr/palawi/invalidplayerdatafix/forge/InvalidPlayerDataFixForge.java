package fr.palawi.invalidplayerdatafix.forge;

import fr.palawi.invalidplayerdatafix.core.ModInfo;
import fr.palawi.invalidplayerdatafix.mc.RescueService;
import net.minecraftforge.fml.common.Mod;

@Mod(ModInfo.MOD_ID)
public final class InvalidPlayerDataFixForge {
    public InvalidPlayerDataFixForge() {
        RescueService.init(new ForgeBridge(), "1.20-1.20.1");
    }
}
