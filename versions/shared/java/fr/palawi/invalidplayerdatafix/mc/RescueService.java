package fr.palawi.invalidplayerdatafix.mc;

import fr.palawi.invalidplayerdatafix.core.ModInfo;
import fr.palawi.invalidplayerdatafix.core.attribution.Attribution;
import fr.palawi.invalidplayerdatafix.core.attribution.Suspect;
import fr.palawi.invalidplayerdatafix.core.config.RescueConfig;
import fr.palawi.invalidplayerdatafix.core.incident.Incident;
import fr.palawi.invalidplayerdatafix.core.incident.IncidentRecorder;
import fr.palawi.invalidplayerdatafix.core.incident.IncidentStore;
import fr.palawi.invalidplayerdatafix.core.incident.Outcome;
import fr.palawi.invalidplayerdatafix.core.incident.Trigger;
import fr.palawi.invalidplayerdatafix.core.io.FormerName;
import fr.palawi.invalidplayerdatafix.core.nbt.NbtCompound;
import fr.palawi.invalidplayerdatafix.core.nbt.NbtFormatException;
import fr.palawi.invalidplayerdatafix.core.rescue.RescueFlow;
import fr.palawi.invalidplayerdatafix.core.rescue.RescueResult;
import fr.palawi.invalidplayerdatafix.core.rescue.RescueState;
import fr.palawi.invalidplayerdatafix.core.rescue.SourceFiles;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Entry points called by the mixins of every band, on the server thread. The flow itself is in the
 * core ({@link RescueFlow}); this class adds what is around it: backups, persistence, reports and
 * messages (SPEC.md section 3). What depends on the game version goes through {@link GameJoin}.
 */
public final class RescueService {
    private static final Logger LOGGER = LoggerFactory.getLogger(ModInfo.MOD_ID);
    private static final Duration PENDING_LIFETIME = Duration.ofMinutes(5);

    private static LoaderBridge bridge;
    private static RescueConfig config = RescueConfig.DEFAULTS;
    private static final RescueState STATE = new RescueState();
    /** On 26.3 the first read of a join can run on a network thread. */
    private static final Map<UUID, Unreadable> UNREADABLE = new ConcurrentHashMap<>();

    private static final Set<Object> FAILED_ATTEMPTS = Collections.newSetFromMap(new WeakHashMap<>());

    private RescueService() {}

    /** A T2 incident started while reading, finished once the player has joined. */
    private record Unreadable(
            Path folder,
            List<String> originals,
            Outcome outcome,
            NbtFormatException error,
            Instant time,
            Path fallback) {}

    /** Starts the mod, unless 0.1.0 is installed next to it; {@code band} is only for the log. */
    public static void init(LoaderBridge loader, String band) {
        if (loader.mods().isInstalled(FormerName.MOD_ID)) {
            LOGGER.error(
                    "[{}] this mod was called Player Data Rescue before, and that version is still installed; this"
                            + " one stays off until the old JAR ({}) is removed",
                    ModInfo.MOD_ID,
                    FormerName.MOD_ID);
            return;
        }
        bridge = loader;
        RescueConfig.Loaded loaded = RescueConfig.open(loader.configDirectory());
        loaded.moved().ifPresent(moved -> LOGGER.info("[{}] config: {}", ModInfo.MOD_ID, moved));
        loaded.warnings().forEach(warning -> LOGGER.warn("[{}] config: {}", ModInfo.MOD_ID, warning));
        config = loaded.config();
        LOGGER.info(ModInfo.loadedLine(loader.loaderName(), band));
    }

    /** False next to 0.1.0, when nothing of this mod may run. */
    static boolean started() {
        return bridge != null;
    }

    static boolean active() {
        return started() && config.enabled();
    }

    static LoaderBridge bridge() {
        return bridge;
    }

    static RescueConfig config() {
        return config;
    }

    /** A player instance of a failed attempt: the game must not save it over the real data. */
    public static void markFailed(Object player) {
        FAILED_ATTEMPTS.add(player);
    }

    public static boolean skipSave(Object player) {
        return !FAILED_ATTEMPTS.isEmpty() && FAILED_ATTEMPTS.contains(player);
    }

    /**
     * The join failed inside the placement try of the login listener. Returns true when the player
     * was rescued and is now in the world; false to let the game disconnect them as it would.
     */
    public static boolean onPlacementFailure(GameJoin join, Exception failure) {
        boolean rescued = false;
        try {
            rescued = rescueAfterPlacementFailure(join, failure);
            return rescued;
        } finally {
            DropService.forget(join.id());
            // The timed hooks of a failed join (the hold, and on 1.20.1 the read of each attempt)
            // never reach the normal path report, so their time must not end up in the next join's.
            Timing.take(join.id());
            // Entries a queued restore put into this join's data are decided once the rescue,
            // if any, has put the player in the world or given up.
            RestoreService.afterPlacementFailure(join, rescued);
        }
    }

    private static boolean rescueAfterPlacementFailure(GameJoin join, Exception failure) {
        if (!active()) {
            return false;
        }
        if (STATE.skipRescue(join.server(), join.id())) {
            LOGGER.warn(
                    "[{}] {} failed to join again; the last failure was not data-related, so no rescue is tried"
                            + " until the server restarts",
                    ModInfo.MOD_ID,
                    join.name());
            return false;
        }
        UNREADABLE.remove(join.id());
        try {
            return rescue(join, failure);
        } catch (Exception | LinkageError e) {
            LOGGER.error(
                    "[{}] the rescue of {} failed; the player is disconnected as without this mod",
                    ModInfo.MOD_ID,
                    join.name(),
                    e);
            return false;
        }
    }

    private static boolean rescue(GameJoin join, Exception failure) throws IOException {
        DataSource source = join.source();
        Optional<NbtCompound> original = source.read();
        if (original.isEmpty()) {
            if (source.backupFiles().stream().anyMatch(Files::exists)) {
                LOGGER.warn(
                        "[{}] {} could not join, and the saved data cannot be read; nothing to rescue",
                        ModInfo.MOD_ID,
                        join.name());
                return false;
            }
            return diagnoseNewPlayer(join, failure);
        }
        // A half-placed player (T3) leaves before any attempt loads the same player again, and is
        // never saved, whatever happens next.
        join.discardHalfPlaced();
        RescueFlow flow = new RescueFlow(join.attempts(source), bridge.mods(), join.spawn());
        Trigger trigger = flow.classify(original.get());
        if (trigger == Trigger.T3 && !config.rescuePlacementFailures()) {
            source.restore();
            return false;
        }
        Path folder = WorldFolder.store(join.worldDirectory()).create(join.id(), LocalDateTime.now());
        List<String> originals;
        try {
            originals = IncidentStore.backup(folder, source.backupFiles());
        } catch (IOException e) {
            source.restore();
            LOGGER.error(
                    "[{}] could not back up the data of {} to {}; no rescue without a backup",
                    ModInfo.MOD_ID,
                    join.name(),
                    folder,
                    e);
            return false;
        }
        if (config.logFullStackTraces()) {
            LOGGER.warn("[{}] {} could not join; rescuing, incident {}", ModInfo.MOD_ID, join.name(), folder, failure);
        } else {
            LOGGER.warn(
                    "[{}] {} could not join ({}); rescuing, incident {}",
                    ModInfo.MOD_ID,
                    join.name(),
                    describe(failure),
                    folder);
        }
        RescueResult result;
        try {
            result = flow.run(original.get(), trigger, failure);
        } catch (RuntimeException | LinkageError e) {
            source.restore();
            throw e;
        }
        DropService.Search dropped = null;
        if (result.outcome() != Outcome.NOT_DATA_RELATED) {
            dropped = DropService.search(join);
            result = result.with(dropped.asides());
        }
        RestoreService.rescued(join, result, folder);
        Incident incident;
        try {
            incident = IncidentRecorder.record(
                    context(join, folder, originals),
                    result,
                    original.get().number("DataVersion").map(Number::intValue));
        } catch (IOException | RuntimeException e) {
            if (result.outcome() == Outcome.NOT_DATA_RELATED) {
                source.restore();
                STATE.markNotDataRelated(join.server(), join.id());
                throw e;
            }
            // The player is already in the world with the rescued data: keep them in.
            LOGGER.error(
                    "[{}] {} was rescued, but the reports could not be written to {}",
                    ModInfo.MOD_ID,
                    join.name(),
                    folder,
                    e);
            RestoreService.unrecorded(join, result);
            DropService.lost(join, result.aside(), dropped);
            incident = null;
        }
        if (result.outcome() == Outcome.NOT_DATA_RELATED) {
            source.restore();
            STATE.markNotDataRelated(join.server(), join.id());
            LOGGER.error(
                    "[{}] {} could not join, and the saved data is not the cause (even a minimal profile failed);"
                            + " nothing was changed. Diagnosis: {}",
                    ModInfo.MOD_ID,
                    join.name(),
                    folder.resolve("report.txt"));
            tellOperators(join, incident, folder);
            return false;
        }
        if (incident != null) {
            DropService.clearSlots(join, dropped, incident, folder);
        }
        saveAndPrune(join);
        if (incident != null) {
            announce(
                    join,
                    incident,
                    folder,
                    "rescued %s (%s, %s): %s part(s) set aside after %s attempt(s)"
                            .formatted(
                                    join.name(),
                                    result.trigger(),
                                    result.outcome().name().toLowerCase(Locale.ROOT),
                                    incident.entries().size(),
                                    result.attempts()));
            RecurringService.rescued(join, result);
        }
        return true;
    }

    /**
     * A player with no saved data at all could not join: whatever failed, the saved data is not
     * the cause (SPEC.md section 2). Writes the diagnosis and tries no rescue until a restart.
     */
    private static boolean diagnoseNewPlayer(GameJoin join, Exception failure) throws IOException {
        join.discardHalfPlaced();
        Path folder = WorldFolder.store(join.worldDirectory()).create(join.id(), LocalDateTime.now());
        List<Suspect> suspects = Attribution.rank(List.of(), Attribution.frames(failure, bridge.mods()), bridge.mods());
        RescueResult result =
                new RescueResult(Trigger.T3, Outcome.NOT_DATA_RELATED, List.of(), List.of(), suspects, failure, 0);
        Incident incident = IncidentRecorder.record(context(join, folder, List.of()), result, Optional.empty());
        STATE.markNotDataRelated(join.server(), join.id());
        LOGGER.error(
                "[{}] {} could not join as a new player with no saved data, so the saved data is not the cause."
                        + " Diagnosis: {}",
                ModInfo.MOD_ID,
                join.name(),
                folder.resolve("report.txt"));
        tellOperators(join, incident, folder);
        return false;
    }

    /** The exception and its causes in one line, for the log. */
    private static String describe(Throwable failure) {
        StringBuilder text = new StringBuilder(String.valueOf(failure));
        Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        seen.add(failure);
        for (Throwable cause = failure.getCause(); cause != null && seen.add(cause); cause = cause.getCause()) {
            text.append(", caused by ").append(cause);
        }
        return text.toString();
    }

    /**
     * The game could not load a player file while reading it (T2). Backs up both files before
     * any save can replace them. {@code gameReadsOld} is true on 1.21.1 and 26.3, where the game reads
     * {@code .dat_old} itself whatever the config says. On 1.20.1 it does not, and the returned
     * file is the {@code .dat_old} the band loads instead, when it is readable and the fallback is on.
     */
    public static Optional<Path> onUnreadableFile(
            UUID id, String name, Path playerDirectory, Path worldDirectory, boolean gameReadsOld) {
        long start = Timing.start();
        try {
            if (!active()) {
                return Optional.empty();
            }
            Unreadable known = UNREADABLE.get(id);
            if (known != null && Duration.between(known.time(), Instant.now()).compareTo(PENDING_LIFETIME) < 0) {
                return Optional.ofNullable(known.fallback());
            }
            Path main = playerDirectory.resolve(id + ".dat");
            Optional<NbtFormatException> parseError = SourceFiles.unreadable(main);
            if (parseError.isEmpty() && SourceFiles.readable(main).isEmpty()) {
                return Optional.empty();
            }
            NbtFormatException error = parseError.orElseGet(
                    () -> new NbtFormatException("the game could not load it, although its format is valid"));
            Path old = SourceFiles.old(main);
            Path folder = WorldFolder.store(worldDirectory).create(id, LocalDateTime.now());
            List<String> originals = IncidentStore.backup(folder, List.of(main, old));
            boolean oldReadable = SourceFiles.readable(old).isPresent();
            boolean modReadsOld = !gameReadsOld && config.useDatOldFallback() && oldReadable;
            Outcome outcome =
                    oldReadable && (gameReadsOld || modReadsOld) ? Outcome.PREVIOUS_SAVE : Outcome.UNREADABLE_FILE;
            Path fallback = modReadsOld ? old : null;
            UNREADABLE.put(id, new Unreadable(folder, originals, outcome, error, Instant.now(), fallback));
            LOGGER.warn(
                    "[{}] the player file of {} cannot be read ({}); both files are backed up in {}",
                    ModInfo.MOD_ID,
                    name,
                    error.getMessage(),
                    folder);
            return Optional.ofNullable(fallback);
        } catch (IOException | RuntimeException e) {
            LOGGER.error("[{}] could not back up the unreadable player file of {}", ModInfo.MOD_ID, name, e);
            return Optional.empty();
        } finally {
            Timing.stop(id, start);
        }
    }

    /** True from a T2 until the end of that join. */
    static boolean isUnreadable(UUID id) {
        return UNREADABLE.containsKey(id);
    }

    /** The {@code .dat_old} chosen for a pending T2 of this player, if any. */
    public static Optional<Path> previousSave(UUID id) {
        if (UNREADABLE.isEmpty()) {
            return Optional.empty();
        }
        Unreadable pending = UNREADABLE.get(id);
        return pending == null ? Optional.empty() : Optional.ofNullable(pending.fallback());
    }

    /**
     * The game could not load the {@code .dat_old} of a pending T2 that this mod can read: the player
     * starts from scratch. {@code failure} is null on 1.21.1 and 26.3, where the game keeps it to itself.
     */
    public static void previousSaveFailed(UUID id, String name, Exception failure) {
        UNREADABLE.computeIfPresent(id, (key, known) -> {
            if (known.outcome() != Outcome.PREVIOUS_SAVE) {
                return known;
            }
            LOGGER.error(
                    "[{}] the previous save of {} could not be loaded either{}",
                    ModInfo.MOD_ID,
                    name,
                    failure == null ? "; the game does not say why" : "",
                    failure);
            return new Unreadable(
                    known.folder(), known.originals(), Outcome.UNREADABLE_FILE, known.error(), known.time(), null);
        });
    }

    /**
     * The game placed the player without a rescue. Sets aside what it dropped from their data
     * (T4), then ends the restore and the recurring issues of this join.
     */
    public static void onPlaced(GameJoin join) {
        long start = Timing.start();
        try {
            if (!join.placed()) {
                return;
            }
            boolean loadedWhole = DropService.finish(join);
            RestoreService.joined(join);
            if (loadedWhole) {
                RecurringService.joined(join);
            }
        } finally {
            Timing.stop(join.id(), start);
        }
    }

    /** The login handler returned. Finishes a T2 incident once the player is in the world. */
    public static void onLoginFinished(GameJoin join) {
        long start = Timing.start();
        DropService.forget(join.id());
        Unreadable pending = UNREADABLE.isEmpty() ? null : UNREADABLE.remove(join.id());
        boolean placed = join.placed();
        Timing.stop(join.id(), start);
        if (Timing.ENABLED) {
            long[] cost = Timing.take(join.id());
            LOGGER.info(
                    "[{}] normal path for {}: {} us in {} hook call(s)",
                    ModInfo.MOD_ID,
                    join.name(),
                    String.format(Locale.ROOT, "%.1f", cost[0] / 1000.0),
                    cost[1]);
        }
        if (pending == null || !placed) {
            return;
        }
        Incident incident = null;
        try {
            incident = IncidentRecorder.recordUnreadable(
                    context(join, pending.folder(), pending.originals()), pending.outcome(), pending.error());
        } catch (IOException | RuntimeException e) {
            LOGGER.error("[{}] could not write the report of {}", ModInfo.MOD_ID, join.name(), e);
        }
        saveAndPrune(join);
        if (incident != null) {
            announce(
                    join,
                    incident,
                    pending.folder(),
                    join.name() + " joined with "
                            + (pending.outcome() == Outcome.PREVIOUS_SAVE
                                    ? "the previous save"
                                    : "no saved data (unreadable file)")
                            + " (T2)");
        }
    }

    /** The player is in the world without what was set aside: that is what must be on disk. */
    static void saveAndPrune(GameJoin join) {
        try {
            join.save();
        } catch (RuntimeException | LinkageError e) {
            // The game saves the player again later, at the latest when they leave.
            LOGGER.error("[{}] {} was rescued, but saving them right away failed", ModInfo.MOD_ID, join.name(), e);
        }
        try {
            WorldFolder.store(join.worldDirectory()).prune(join.id(), config.maxIncidentsPerPlayer());
        } catch (IOException | RuntimeException e) {
            LOGGER.error("[{}] could not remove the oldest incidents of {}", ModInfo.MOD_ID, join.name(), e);
        }
    }

    /** Tells the log, the player and the operators about a rescue whose reports are written. */
    static void announce(GameJoin join, Incident incident, Path folder, String line) {
        LOGGER.warn("[{}] {}. Report: {}", ModInfo.MOD_ID, line, folder.resolve("report.txt"));
        if (config.notifyPlayer()) {
            send(join, "the message to the player", () -> join.tellPlayer(incident));
        }
        tellOperators(join, incident, folder);
    }

    private static void tellOperators(GameJoin join, Incident incident, Path folder) {
        if (config.notifyOperators()) {
            send(
                    join,
                    "the message to the operators",
                    () -> join.tellOperators(incident, shown(join, folder), config.commandPermissionLevel()));
        }
    }

    /**
     * Sends one message of this join. By then the outcome of the join is settled, and a message that
     * cannot be sent must not change it. Returns false for such a message.
     */
    static boolean send(GameJoin join, String what, Runnable message) {
        try {
            message.run();
            return true;
        } catch (RuntimeException | LinkageError e) {
            LOGGER.error("[{}] could not send {} about {}", ModInfo.MOD_ID, what, join.name(), e);
            return false;
        }
    }

    /** A path of the world folder as the messages show it. */
    static String shown(GameJoin join, Path path) {
        return join.worldDirectory()
                .toAbsolutePath()
                .normalize()
                .relativize(path.toAbsolutePath().normalize())
                .toString()
                .replace('\\', '/');
    }

    static IncidentRecorder.Context context(GameJoin join, Path folder, List<String> originals) {
        return new IncidentRecorder.Context(
                join.id(),
                join.name(),
                folder,
                Instant.now(),
                new Incident.Versions(
                        join.minecraftVersion(), bridge.loaderName(), bridge.loaderVersion(), bridge.modVersion()),
                originals);
    }
}
