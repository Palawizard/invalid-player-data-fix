package fr.palawi.invalidplayerdatafix.mc;

import fr.palawi.invalidplayerdatafix.core.Fixtures;
import fr.palawi.invalidplayerdatafix.core.data.CoreValues;
import fr.palawi.invalidplayerdatafix.core.incident.Incident;
import fr.palawi.invalidplayerdatafix.core.nbt.NbtCompound;
import fr.palawi.invalidplayerdatafix.core.recurring.RecurringIssues;
import fr.palawi.invalidplayerdatafix.core.rescue.RescueTarget;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * A join of a player whose file is a real one (fixtures/README.md), on a game that cannot load the
 * test mod's {@code pdrtest:broken}, or that places nobody. {@link #events} lists what the rescue
 * asked for.
 */
final class FakeJoin implements GameJoin {
    final List<String> events = new ArrayList<>();
    final Path file;
    private final Object server;
    private final Path world;
    private final UUID id;
    boolean placementFails;
    boolean saveFails;
    boolean messagesFail;
    boolean placed;
    /** The drops that work before one throws. */
    int dropsBeforeFailure = Integer.MAX_VALUE;

    FakeJoin(Object server, Path world, UUID id, String fixture) throws IOException {
        this.server = server;
        this.world = world;
        this.id = id;
        this.file = world.resolve("playerdata").resolve(id + ".dat");
        Files.createDirectories(file.getParent());
        if (!Files.exists(file)) {
            Files.copy(Fixtures.path(fixture), file);
        }
    }

    /** What the login listener does with a player the game cannot load. */
    boolean fail() {
        return RescueService.onPlacementFailure(this, new IllegalStateException("the vanilla join failed"));
    }

    @Override
    public Object server() {
        return server;
    }

    @Override
    public UUID id() {
        return id;
    }

    @Override
    public String name() {
        return "Bot";
    }

    @Override
    public Path worldDirectory() {
        return world;
    }

    @Override
    public String minecraftVersion() {
        return "1.20.1";
    }

    @Override
    public DataSource source() {
        return new DataSource.PlayerFile(file);
    }

    @Override
    public RescueTarget attempts(DataSource source) {
        return new RescueTarget() {
            @Override
            public void loadOnly(NbtCompound data) {
                if (data.contains("pdrtest:broken")) {
                    throw new IllegalStateException("cannot read pdrtest:broken");
                }
            }

            @Override
            public void place(NbtCompound data) {
                if (placementFails) {
                    throw new IllegalStateException("nobody can be placed");
                }
                loadOnly(data);
                source.write(data);
                placed = true;
            }
        };
    }

    @Override
    public CoreValues.Spawn spawn() {
        return new CoreValues.Spawn(0.5, 64, 0.5, "minecraft:overworld");
    }

    @Override
    public void discardHalfPlaced() {}

    @Override
    public boolean placed() {
        return placed;
    }

    @Override
    public void save() {
        events.add("save");
        if (saveFails) {
            throw new IllegalStateException("cannot save");
        }
    }

    @Override
    public void tellPlayer(Incident incident) {
        message("player");
    }

    @Override
    public void tellRestored(int entries) {
        message("restored");
    }

    @Override
    public DropAtFeet dropAtFeet(NbtCompound stack, Optional<Integer> dataVersion) {
        events.add("drop");
        if (dropsBeforeFailure-- == 0) {
            throw new IllegalStateException("another mod failed on the drop");
        }
        return DropAtFeet.DROPPED;
    }

    @Override
    public int tellOperatorsRecurring(RecurringIssues.Issue issue, String file, int permissionLevel) {
        return 0;
    }

    @Override
    public void tellOperators(Incident incident, String folder, int permissionLevel) {
        message("operators");
    }

    private void message(String to) {
        events.add(to);
        if (messagesFail) {
            throw new IllegalStateException("cannot send");
        }
    }
}
