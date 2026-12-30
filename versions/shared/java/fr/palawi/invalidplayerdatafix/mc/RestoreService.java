package fr.palawi.invalidplayerdatafix.mc;

import fr.palawi.invalidplayerdatafix.core.ModInfo;
import fr.palawi.invalidplayerdatafix.core.incident.Incident;
import fr.palawi.invalidplayerdatafix.core.incident.IncidentRecorder;
import fr.palawi.invalidplayerdatafix.core.incident.Outcome;
import fr.palawi.invalidplayerdatafix.core.io.AtomicFiles;
import fr.palawi.invalidplayerdatafix.core.nbt.NbtCompound;
import fr.palawi.invalidplayerdatafix.core.nbt.Snbt;
import fr.palawi.invalidplayerdatafix.core.rescue.RescueResult;
import fr.palawi.invalidplayerdatafix.core.restore.RestoreJoin;
import fr.palawi.invalidplayerdatafix.core.restore.RestorePending;
import fr.palawi.invalidplayerdatafix.core.restore.RestoreQueue;
import fr.palawi.invalidplayerdatafix.core.restore.WaitingPlayers;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The join side of a restore (SPEC.md section 7.1, ADR-PDR-013), around {@link RestoreJoin}: at
 * the start of a join, before the game reads the player's data, the entries an operator queued go
 * into that data; where the join ends decides each one. Called on the server thread.
 */
public final class RestoreService {
    private static final Logger LOGGER = LoggerFactory.getLogger(ModInfo.MOD_ID);

    /** Joins of this process with a restore record on disk, waiting for their result. */
    private static final Map<UUID, Active> ACTIVE = new HashMap<>();

    private static final WaitingPlayers WAITING = new WaitingPlayers();

    /**
     * A join with a restore record: the source it wrote the merged data to, if it did, the
     * incident it made, and what is neither in the world nor in that incident.
     */
    private static final class Active {
        final DataSource written;
        RescueResult rescue;
        Path incident;
        final List<RestoreJoin.Missing> missing = new ArrayList<>();
        String unknown;

        Active(DataSource written) {
            this.written = written;
        }
    }

    private RestoreService() {}

    /** A command queued entries for this player. */
    static void queued(Object server, Path world, UUID player) throws IOException {
        waiting(server, world).add(player);
    }

    /**
     * At the start of a join, before the game reads the data. The join's source is only asked for
     * when this player has entries waiting, so a normal join does no IO here.
     */
    public static void beforeRead(GameJoin join) {
        UUID id = join.id();
        long start = Timing.start();
        try {
            if (!RescueService.active()) {
                return;
            }
            // A join of this player that never reported its result: its record is settled from disk.
            ACTIVE.remove(id);
            if (!waiting(join.server(), join.worldDirectory()).contains(id)) {
                return;
            }
            Path root = root(join);
            DataSource data = join.source();
            RestoreJoin.recover(root, id, sha(data));
            DataSource written = null;
            if (AtomicFiles.exists(RestoreQueue.file(root, id))) {
                if (RescueService.isUnreadable(id)) {
                    LOGGER.warn(
                            "[{}] the game cannot load the player file of {}; their queued entries wait for the next"
                                    + " join",
                            ModInfo.MOD_ID,
                            join.name());
                } else if (apply(join, data)) {
                    written = data;
                }
            }
            if (AtomicFiles.exists(RestorePending.file(root, id))) {
                ACTIVE.put(id, new Active(written));
            }
            forgetIfDone(join);
        } catch (IOException | RuntimeException e) {
            LOGGER.error(
                    "[{}] the queued restore of {} failed; the player joins without it",
                    ModInfo.MOD_ID,
                    join.name(),
                    e);
        } finally {
            Timing.stop(id, start);
        }
    }

    /** Puts the queue into the data; true when merged data was written. */
    private static boolean apply(GameJoin join, DataSource source) throws IOException {
        Optional<NbtCompound> current = source.read();
        if (current.isEmpty()) {
            LOGGER.warn(
                    "[{}] {} has entries to restore, but no readable saved data to put them in; they stay queued",
                    ModInfo.MOD_ID,
                    join.name());
            return false;
        }
        Path root = root(join);
        IncidentRecorder.Context context = new IncidentRecorder.Context(
                join.id(),
                join.name(),
                root,
                Instant.now(),
                new Incident.Versions(
                        join.minecraftVersion(),
                        RescueService.bridge().loaderName(),
                        RescueService.bridge().loaderVersion(),
                        RescueService.bridge().modVersion()),
                List.of());
        Optional<RestoreJoin.Prepared> prepared = RestoreJoin.prepare(
                root,
                context,
                current.get(),
                source.backupFiles(),
                sha(source),
                RescueService.bridge().attachmentContainer(),
                (item, failure) -> LOGGER.error(
                        "[{}] could not read entry {} of incident {} of {}; it stays queued",
                        ModInfo.MOD_ID,
                        item.entry(),
                        item.incident(),
                        join.name(),
                        failure));
        if (prepared.isEmpty()) {
            LOGGER.warn(
                    "[{}] none of the entries queued for {} could be restored now; /playerdatafix show has the reason of"
                            + " each one that failed",
                    ModInfo.MOD_ID,
                    join.name());
            return false;
        }
        try {
            source.write(prepared.get().data());
        } catch (RuntimeException e) {
            try {
                RestoreJoin.abort(root, join.id());
            } catch (IOException | RuntimeException again) {
                // Without the record, the entries stay set aside in their incident: nothing reached the data.
                Optional<RestorePending> left = RestorePending.read(root, join.id());
                if (left.isPresent() && !left.get().items().isEmpty()) {
                    Files.deleteIfExists(RestorePending.file(root, join.id()));
                }
            }
            throw e;
        }
        LOGGER.warn(
                "[{}] restoring {} entr{} for {}; the data before is backed up in {}",
                ModInfo.MOD_ID,
                prepared.get().applied(),
                prepared.get().applied() == 1 ? "y" : "ies",
                join.name(),
                prepared.get().backup());
        return true;
    }

    /**
     * The game placed the player itself. What it dropped from the data (T4) counts as set aside
     * by a rescue.
     */
    static void joined(GameJoin join) {
        if (RescueService.isUnreadable(join.id())) {
            unknown(join, "the game could not load the player file it was put into");
        }
        Active active = ACTIVE.remove(join.id());
        if (active != null) {
            finish(join, inWorld(active));
        }
    }

    private static RestoreJoin.End inWorld(Active active) {
        RescueResult rescue = active.rescue;
        RestoreJoin.End end = rescue == null || active.incident == null
                ? RestoreJoin.End.joined()
                : RestoreJoin.End.rescued(
                        active.incident.getFileName().toString(),
                        rescue.outcome(),
                        rescue.aside().stream().map(RescueResult.SetAside::unit).toList());
        end = end.missing(active.missing);
        return active.unknown == null ? end : end.unknown(active.unknown);
    }

    /** The rescue of this join ran; where the join ends is decided once the rescue returns. */
    static void rescued(GameJoin join, RescueResult result, Path incident) {
        Active active = ACTIVE.get(join.id());
        if (active != null) {
            active.rescue = result;
            active.incident = incident;
        }
    }

    /**
     * The report of this join's rescue could not be written, so no restore can read that incident.
     * {@link #missing} takes what it would have held.
     */
    static void unrecorded(GameJoin join, RescueResult result) {
        Active active = ACTIVE.get(join.id());
        if (active == null) {
            return;
        }
        active.incident = null;
        if (result.outcome() != Outcome.RESCUED) {
            unknown(join, "it was set aside again, but that report could not be written (see the server log)");
        }
    }

    /** Neither the world nor an incident of this join is sure to hold these. */
    static void missing(GameJoin join, List<RestoreJoin.Missing> missing) {
        Active active = ACTIVE.get(join.id());
        if (active != null) {
            active.missing.addAll(missing);
        }
    }

    /** The player is in the world, but what the game loaded could not be checked. */
    static void unknown(GameJoin join, String reason) {
        Active active = ACTIVE.get(join.id());
        if (active != null) {
            active.unknown = reason;
        }
    }

    /**
     * The placement of this join failed, and the rescue, if any, has returned. When it placed the
     * player, its result decides each entry. Otherwise the data is put back as it was before the
     * restore (after the rescue put back what it read, the merged data), and the half-placed
     * player, loaded from the merged data, is removed without a save, so the entries are back in
     * their incident only.
     */
    static void afterPlacementFailure(GameJoin join, boolean rescued) {
        Active active = ACTIVE.remove(join.id());
        if (active == null) {
            return;
        }
        if (rescued) {
            finish(join, inWorld(active));
            return;
        }
        try {
            if (active.written != null) {
                join.discardHalfPlaced();
                active.written.restore();
            }
            String reason = active.incident == null
                    ? "the join failed; the data was put back as it was before the restore (see the server log)"
                    : "the join failed (incident " + active.incident.getFileName()
                            + "); the data was put back as it was before the restore";
            RestoreJoin.afterJoin(root(join), join.id(), RestoreJoin.End.notPlaced(reason));
        } catch (IOException | RuntimeException e) {
            // The record stays on disk: the next join settles it from what the player file holds.
            LOGGER.error(
                    "[{}] could not put back the data of {} as it was before the restore",
                    ModInfo.MOD_ID,
                    join.name(),
                    e);
        }
    }

    private static void finish(GameJoin join, RestoreJoin.End end) {
        try {
            RestoreJoin.Delivery delivery = RestoreJoin.afterJoin(root(join), join.id(), end);
            List<RestoreJoin.Drop> unread = new ArrayList<>();
            List<RestoreJoin.Drop> refused = new ArrayList<>();
            dropAtFeet(join, delivery.drops(), unread, refused);
            int restored = RestoreJoin.delivered(root(join), join.id(), delivery, unread, refused);
            if (restored + delivery.setAsideAgain() > 0) {
                LOGGER.warn(
                        "[{}] {} joined with {} restored entr{}, {} set aside again",
                        ModInfo.MOD_ID,
                        join.name(),
                        restored,
                        restored == 1 ? "y" : "ies",
                        delivery.setAsideAgain());
            }
            if (restored > 0) {
                RescueService.send(join, "the restore message", () -> join.tellRestored(restored));
            }
            forgetIfDone(join);
        } catch (IOException | RuntimeException e) {
            LOGGER.error("[{}] could not record the restore of {}", ModInfo.MOD_ID, join.name(), e);
        }
    }

    /** Fills {@code unread} with the stacks the game could not read, {@code refused} with those another mod stopped. */
    private static void dropAtFeet(
            GameJoin join,
            List<RestoreJoin.Drop> drops,
            List<RestoreJoin.Drop> unread,
            List<RestoreJoin.Drop> refused) {
        int dropped = 0;
        for (RestoreJoin.Drop drop : drops) {
            switch (drop(join, drop.loose())) {
                case DROPPED -> dropped++;
                case UNREAD -> {
                    unread.add(drop);
                    LOGGER.error(
                            "[{}] the game could not read a restored stack of {}, so it was not dropped and is kept: {}",
                            ModInfo.MOD_ID,
                            join.name(),
                            Snbt.write(drop.loose().stack()));
                }
                case REFUSED -> {
                    refused.add(drop);
                    LOGGER.warn(
                            "[{}] a restored stack of {} had no free slot, and another mod stopped or replaced its drop;"
                                    + " check that the player got it: {}",
                            ModInfo.MOD_ID,
                            join.name(),
                            Snbt.write(drop.loose().stack()));
                }
            }
        }
        if (dropped > 0) {
            LOGGER.warn(
                    "[{}] {} had no free slot for {} restored stack(s); dropped at their feet",
                    ModInfo.MOD_ID,
                    join.name(),
                    dropped);
        }
    }

    /**
     * A failure here comes from another mod, while the stack enters the world: it may be there. Counted
     * as refused, since every stack of this join would drop again at the next one otherwise.
     */
    private static GameJoin.DropAtFeet drop(GameJoin join, RestorePending.Loose loose) {
        try {
            return join.dropAtFeet(loose.stack(), loose.dataVersion());
        } catch (RuntimeException | LinkageError e) {
            LOGGER.error("[{}] dropping a restored stack of {} failed", ModInfo.MOD_ID, join.name(), e);
            return GameJoin.DropAtFeet.REFUSED;
        }
    }

    private static void forgetIfDone(GameJoin join) throws IOException {
        Path root = root(join);
        UUID id = join.id();
        if (!WaitingPlayers.isWaiting(root, id)) {
            waiting(join.server(), join.worldDirectory()).remove(id);
        }
    }

    /** The SHA-256 of the file the game reads this player from, as it is on disk now. */
    private static String sha(DataSource source) throws IOException {
        Path file = source.backupFiles().get(0);
        return AtomicFiles.exists(file) ? AtomicFiles.sha256(Files.readAllBytes(file)) : "absent";
    }

    private static Path root(GameJoin join) {
        return WorldFolder.store(join.worldDirectory()).root();
    }

    private static Set<UUID> waiting(Object server, Path world) throws IOException {
        return WAITING.of(
                server,
                () -> WorldFolder.store(world).root(),
                (player, failure) -> LOGGER.error(
                        "[{}] could not read whether {} has a restore waiting; looking again at the next join",
                        ModInfo.MOD_ID,
                        player,
                        failure));
    }
}
