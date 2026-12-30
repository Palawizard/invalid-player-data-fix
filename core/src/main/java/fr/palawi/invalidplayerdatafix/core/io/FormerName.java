package fr.palawi.invalidplayerdatafix.core.io;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Takes over what 0.1.0 wrote under the first name of this mod, "Player Data Rescue"
 * (ADR-PDR-016). Nothing is copied, merged or overwritten: a path moves as a whole or stays.
 */
public final class FormerName {
    public static final String MOD_ID = "playerdatarescue";

    /**
     * Where to read and write from now on.
     *
     * @param moved what was taken over, for the log
     * @param problem what the log must warn about
     */
    public record Choice(Path path, Optional<String> moved, Optional<String> problem) {}

    private FormerName() {}

    /**
     * Moves {@code former} to {@code current} when only {@code former} exists. When both exist,
     * {@code current} is used. When the disk refuses, {@code former} is used where it is, but only
     * once {@code current} is known to be absent.
     */
    public static Choice takeOver(Path current, Path former) {
        boolean currentAbsent = false;
        try {
            boolean currentExists = AtomicFiles.exists(current);
            currentAbsent = !currentExists;
            if (!AtomicFiles.exists(former)) {
                return new Choice(current, Optional.empty(), Optional.empty());
            }
            if (currentExists) {
                return new Choice(
                        current,
                        Optional.empty(),
                        Optional.of(former + " is from before the mod was renamed and is not read, because " + current
                                + " exists too; it is left as it is"));
            }
            Files.move(former, current);
            return new Choice(
                    current,
                    Optional.of("moved " + former + " to " + current.getFileName() + ", the new name of the mod"),
                    Optional.empty());
        } catch (IOException | SecurityException e) {
            if (!currentAbsent) {
                return new Choice(
                        current,
                        Optional.empty(),
                        Optional.of("could not check " + current + " and " + former + " (" + e + "); " + current
                                + " is used, and what " + former + " holds, if anything, is not read"));
            }
            return new Choice(
                    former,
                    Optional.empty(),
                    Optional.of("could not move " + former + " to " + current + " (" + e + "); " + former
                            + " is used until the next start"));
        }
    }
}
