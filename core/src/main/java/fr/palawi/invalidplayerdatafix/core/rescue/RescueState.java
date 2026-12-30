package fr.palawi.invalidplayerdatafix.core.rescue;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Players whose last failure was not data-related. No rescue is tried for them again until the
 * server restarts, which also covers a change of the mod list (SPEC.md section 2). It lives in
 * memory only, per running server: in singleplayer each world opened is a new server.
 */
public final class RescueState {
    private final Map<Object, Set<UUID>> notDataRelated = new WeakHashMap<>();

    public boolean skipRescue(Object server, UUID player) {
        return notDataRelated.getOrDefault(server, Set.of()).contains(player);
    }

    public void markNotDataRelated(Object server, UUID player) {
        notDataRelated.computeIfAbsent(server, s -> new HashSet<>()).add(player);
    }
}
