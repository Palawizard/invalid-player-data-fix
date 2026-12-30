package fr.palawi.invalidplayerdatafix.mc;

import fr.palawi.invalidplayerdatafix.core.ModInfo;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Runs the look at each player the game loads (ADR-PDR-015): timed, and never in the way of the load. */
final class LoadCheck {
    private static final Logger LOGGER = LoggerFactory.getLogger(ModInfo.MOD_ID);

    private LoadCheck() {}

    /** @param odd the player when the load looks odd, empty when nothing can be missing */
    static void run(ServerPlayer player, Supplier<Optional<LoadedPlayer>> odd) {
        UUID id = player.getUUID();
        long start = Timing.start();
        try {
            if (RescueService.active()) {
                DropService.loaded(id, odd.get());
            }
        } catch (RuntimeException | LinkageError e) {
            DropService.unchecked(id);
            LOGGER.error(
                    "[{}] could not check what the game loaded for {} ({}); anything it dropped is lost at the next"
                            + " save, as without this mod",
                    ModInfo.MOD_ID,
                    player.getScoreboardName(),
                    id,
                    e);
        } finally {
            Timing.stop(id, start);
        }
    }
}
