package fr.palawi.invalidplayerdatafix.mc;

import fr.palawi.invalidplayerdatafix.core.ModInfo;
import fr.palawi.invalidplayerdatafix.core.incident.IncidentStore;
import fr.palawi.invalidplayerdatafix.core.incident.WorldFolders;
import fr.palawi.invalidplayerdatafix.core.io.FormerName;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The incident store of each world. */
final class WorldFolder {
    private static final Logger LOGGER = LoggerFactory.getLogger(ModInfo.MOD_ID);
    private static final WorldFolders FOLDERS = new WorldFolders(WorldFolder::log);

    private WorldFolder() {}

    static IncidentStore store(Path world) {
        if (RescueService.bridge() == null) {
            // Nothing moves while the mod is off next to 0.1.0, which still uses its folder.
            return new IncidentStore(world.resolve(IncidentStore.FOLDER));
        }
        return new IncidentStore(FOLDERS.root(world));
    }

    private static void log(FormerName.Choice choice) {
        choice.moved().ifPresent(moved -> LOGGER.info("[{}] {}", ModInfo.MOD_ID, moved));
        choice.problem().ifPresent(problem -> LOGGER.warn("[{}] {}", ModInfo.MOD_ID, problem));
    }
}
