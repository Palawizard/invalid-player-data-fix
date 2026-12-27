package fr.palawi.invalidplayerdatafix.mc;

import fr.palawi.invalidplayerdatafix.core.ModInfo;
import fr.palawi.invalidplayerdatafix.core.incident.IncidentStore;
import fr.palawi.invalidplayerdatafix.core.io.FormerName;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The folder of this mod in each world, taken over from its former name at the first use. */
final class WorldFolder {
    private static final Logger LOGGER = LoggerFactory.getLogger(ModInfo.MOD_ID);

    /**
     * Decided once per world and process: a path handed out earlier must not move while something
     * still writes to it.
     */
    private static final Map<Path, Path> ROOTS = new HashMap<>();

    private WorldFolder() {}

    /** The store of this world. Safe from any thread: a player file can be read outside the server thread. */
    static IncidentStore store(Path world) {
        return new IncidentStore(root(world));
    }

    private static synchronized Path root(Path world) {
        Path current = world.resolve(IncidentStore.FOLDER);
        if (RescueService.bridge() == null) {
            // Nothing moves while the mod is off next to its former version, which still uses its folder.
            return current;
        }
        return ROOTS.computeIfAbsent(world.toAbsolutePath().normalize(), key -> {
            FormerName.Choice choice = FormerName.takeOver(current, world.resolve(FormerName.MOD_ID));
            choice.moved().ifPresent(moved -> LOGGER.info("[{}] {}", ModInfo.MOD_ID, moved));
            choice.problem().ifPresent(problem -> LOGGER.warn("[{}] {}", ModInfo.MOD_ID, problem));
            return choice.path();
        });
    }
}
