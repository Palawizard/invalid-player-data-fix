package fr.palawi.invalidplayerdatafix.core.restore;

import fr.palawi.invalidplayerdatafix.core.incident.IncidentFiles;
import fr.palawi.invalidplayerdatafix.core.io.AtomicFiles;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

/**
 * Players with a queue or a restore record, read from disk once per running server: between two
 * servers of one game, a backup can take the place of the world.
 */
public final class WaitingPlayers {
    /** {@code unread}: the players whose folder is still to be read. */
    private record Known(Set<UUID> waiting, Set<UUID> unread) {}

    private final Map<Object, Known> servers = new WeakHashMap<>();

    /**
     * The live set of this server. A player whose folder the disk cannot read is handed to
     * {@code failed} and read again the next time, so nobody is forgotten and nobody else waits.
     * {@code root} is only asked for while a folder is left to read.
     */
    public Set<UUID> of(Object server, Supplier<Path> root, BiConsumer<UUID, IOException> failed) throws IOException {
        Known known = servers.get(server);
        if (known == null) {
            Set<UUID> unread = new HashSet<>();
            unread.addAll(IncidentFiles.players(root.get(), (player, failure) -> unread.add(player)));
            known = new Known(new HashSet<>(), unread);
            servers.put(server, known);
        }
        if (!known.unread().isEmpty()) {
            Path folder = root.get();
            for (UUID player : List.copyOf(known.unread())) {
                try {
                    if (isWaiting(folder, player)) {
                        known.waiting().add(player);
                    }
                    known.unread().remove(player);
                } catch (IOException e) {
                    failed.accept(player, e);
                }
            }
        }
        return known.waiting();
    }

    /** Throws when the disk fails to answer. */
    public static boolean isWaiting(Path root, UUID player) throws IOException {
        return AtomicFiles.exists(RestoreQueue.file(root, player))
                || AtomicFiles.exists(RestorePending.file(root, player));
    }
}
