package fr.palawi.invalidplayerdatafix.core.restore;

import fr.palawi.invalidplayerdatafix.core.incident.IncidentFiles;
import fr.palawi.invalidplayerdatafix.core.io.AtomicFiles;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Supplier;

/**
 * Players with a queue or a restore record, read from disk once per running server: between two
 * servers of one game, a backup can take the place of the world.
 */
public final class WaitingPlayers {
    private final Map<Object, Set<UUID>> servers = new WeakHashMap<>();

    /** The live set of this server. {@code root} is only asked for the first time. */
    public Set<UUID> of(Object server, Supplier<Path> root) throws IOException {
        Set<UUID> players = servers.get(server);
        if (players == null) {
            players = new HashSet<>();
            Path folder = root.get();
            for (UUID player : IncidentFiles.players(folder)) {
                if (isWaiting(folder, player)) {
                    players.add(player);
                }
            }
            servers.put(server, players);
        }
        return players;
    }

    /** A disk error is thrown, so that nobody is forgotten because of it. */
    public static boolean isWaiting(Path root, UUID player) throws IOException {
        return AtomicFiles.exists(RestoreQueue.file(root, player))
                || AtomicFiles.exists(RestorePending.file(root, player));
    }
}
