package fr.palawi.invalidplayerdatafix.mc;

import fr.palawi.invalidplayerdatafix.core.attribution.ModResolver;
import java.nio.file.Path;

/** What the Minecraft-version code needs from the loader of the band. */
public interface LoaderBridge {
    String loaderName();

    String loaderVersion();

    String modVersion();

    Path configDirectory();

    ModResolver mods();
}
