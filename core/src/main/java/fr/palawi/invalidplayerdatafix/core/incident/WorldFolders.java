package fr.palawi.invalidplayerdatafix.core.incident;

import fr.palawi.invalidplayerdatafix.core.io.AtomicFiles;
import fr.palawi.invalidplayerdatafix.core.io.FormerName;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The folder of this mod in each world, taken over from 0.1.0 at the first use (SPEC.md section
 * 6.1). A folder in use never changes: something may still write to a path given out earlier.
 */
public final class WorldFolders {
    private final Map<Path, Path> roots = new HashMap<>();
    private final Consumer<FormerName.Choice> log;

    /** @param log gets every choice made, with what the server log must say about it */
    public WorldFolders(Consumer<FormerName.Choice> log) {
        this.log = log;
    }

    /** Safe from any thread: a player file can be read outside the server thread. */
    public synchronized Path root(Path world) {
        Path key = world.toAbsolutePath().normalize();
        Path known = roots.get(key);
        if (known != null && !replaceable(known)) {
            return known;
        }
        FormerName.Choice choice =
                FormerName.takeOver(world.resolve(IncidentStore.FOLDER), world.resolve(FormerName.MOD_ID));
        log.accept(choice);
        roots.put(key, choice.path());
        return choice.path();
    }

    /**
     * Nothing was written under the new name yet, so the choice can be made again: in
     * singleplayer, a backup made with 0.1.0 can take the place of the world while the game runs.
     */
    private static boolean replaceable(Path root) {
        try {
            return root.endsWith(IncidentStore.FOLDER) && !AtomicFiles.exists(root);
        } catch (IOException | SecurityException e) {
            return false;
        }
    }
}
