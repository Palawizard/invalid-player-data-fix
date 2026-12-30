package fr.palawi.invalidplayerdatafix.mc;

import fr.palawi.invalidplayerdatafix.core.attribution.ModResolver;
import java.nio.file.Path;

/** What the Minecraft-version code needs from the loader of the band. */
public interface LoaderBridge {
    String loaderName();

    /** The key of a player's data under which this loader saves the attachments of mods. */
    String attachmentContainer();

    String loaderVersion();

    String modVersion();

    Path configDirectory();

    ModResolver mods();
}
