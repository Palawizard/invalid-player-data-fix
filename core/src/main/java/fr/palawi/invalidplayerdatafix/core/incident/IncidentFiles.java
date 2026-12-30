package fr.palawi.invalidplayerdatafix.core.incident;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import fr.palawi.invalidplayerdatafix.core.io.AtomicFiles;
import fr.palawi.invalidplayerdatafix.core.nbt.NbtCompound;
import fr.palawi.invalidplayerdatafix.core.nbt.NbtIo;
import fr.palawi.invalidplayerdatafix.core.restore.RestoreMerge;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.stream.Stream;

/**
 * Reads the incidents the store wrote, and changes the status of their entries, for the commands
 * of SPEC.md section 7. The statuses live in {@code quarantine.json} and {@code report.json}, and
 * both files are rewritten atomically.
 */
public final class IncidentFiles {
    private static final Gson GSON =
            new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private IncidentFiles() {}

    /** One entry as the reports list it. */
    public record Entry(
            String id,
            String description,
            EntryStatus status,
            Optional<String> payload,
            Optional<String> statusReason) {}

    /** What the commands show of an incident. */
    public record Summary(
            UUID playerId,
            String playerName,
            String folder,
            String time,
            String trigger,
            String outcome,
            String summary,
            String nextStep,
            List<Entry> entries) {

        public long count(EntryStatus status) {
            return entries.stream().filter(e -> e.status() == status).count();
        }
    }

    /**
     * The players with a folder in the store, by UUID. One whose folder the disk fails to answer for
     * is handed to {@code failed} and left out, so it does not hide the others.
     */
    public static List<UUID> players(Path root, BiConsumer<UUID, IOException> failed) throws IOException {
        if (!AtomicFiles.exists(root)) {
            return List.of();
        }
        List<UUID> players = new ArrayList<>();
        for (Path dir : children(root)) {
            Optional<UUID> player = parseUuid(dir.getFileName().toString());
            if (player.isEmpty()) {
                continue;
            }
            try {
                if (isFolder(dir)) {
                    players.add(player.get());
                }
            } catch (IOException e) {
                failed.accept(player.get(), e);
            }
        }
        players.sort(Comparator.comparing(UUID::toString));
        return players;
    }

    private static List<Path> children(Path dir) throws IOException {
        try (Stream<Path> list = Files.list(dir)) {
            return list.toList();
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
    }

    /** Unlike {@code Files.isDirectory}, does not take a disk error for a missing folder. */
    private static boolean isFolder(Path path) throws IOException {
        try {
            return Files.readAttributes(path, BasicFileAttributes.class).isDirectory();
        } catch (NoSuchFileException e) {
            return false;
        }
    }

    /** True for a folder with a report. Throws when the disk fails to answer. */
    public static boolean isIncident(Path folder) throws IOException {
        return isFolder(folder) && AtomicFiles.exists(folder.resolve("report.json"));
    }

    /**
     * The incident folders of a player, oldest first. One the disk fails to answer for is handed to
     * {@code failed} and left out, so it does not hide the others.
     */
    public static List<Path> incidents(Path root, UUID player, BiConsumer<Path, IOException> failed)
            throws IOException {
        Path dir = root.resolve(player.toString());
        if (!isFolder(dir)) {
            return List.of();
        }
        List<Path> incidents = new ArrayList<>();
        for (Path folder : children(dir)) {
            try {
                if (isIncident(folder)) {
                    incidents.add(folder);
                }
            } catch (IOException e) {
                failed.accept(folder, e);
            }
        }
        incidents.sort(Comparator.comparing(p -> p.getFileName().toString()));
        return incidents;
    }

    /** The latest incident of a player that can be read; the unreadable ones met go to {@code failed}. */
    public static Optional<Summary> latest(Path root, UUID player, BiConsumer<Path, IOException> failed)
            throws IOException {
        List<Path> incidents = incidents(root, player, failed);
        for (int i = incidents.size() - 1; i >= 0; i--) {
            try {
                return Optional.of(read(incidents.get(i)));
            } catch (IOException e) {
                failed.accept(incidents.get(i), e);
            }
        }
        return Optional.empty();
    }

    /**
     * A player of the store by UUID, or by the name their latest readable incident was
     * written with (case ignored), for players who are not online. Throws when nobody matches and the files of
     * some players could not be read, since the name may be theirs.
     */
    public static Optional<UUID> findPlayer(Path root, String nameOrUuid) throws IOException {
        Optional<UUID> uuid = parseUuid(nameOrUuid);
        if (uuid.isPresent()) {
            return uuid;
        }
        List<IOException> failures = new ArrayList<>();
        for (UUID player : players(root, (unread, failure) -> failures.add(failure))) {
            try {
                Optional<Summary> latest = latest(root, player, (incident, failure) -> failures.add(failure));
                if (latest.isPresent() && latest.get().playerName().equalsIgnoreCase(nameOrUuid)) {
                    return Optional.of(player);
                }
            } catch (IOException e) {
                failures.add(e);
            }
        }
        if (!failures.isEmpty()) {
            throw failures.get(0);
        }
        return Optional.empty();
    }

    public static Summary read(Path incident) throws IOException {
        Path file = incident.resolve("report.json");
        JsonObject report = json(file);
        try {
            return summary(report);
        } catch (RuntimeException e) {
            // Valid JSON that is not a report: a missing field, or a status this version does not know.
            throw new IOException("cannot read " + file + ": " + e.getMessage(), e);
        }
    }

    private static Summary summary(JsonObject report) {
        List<Entry> entries = new ArrayList<>();
        for (JsonElement element : report.getAsJsonArray("entries")) {
            JsonObject entry = element.getAsJsonObject();
            entries.add(new Entry(
                    entry.get("id").getAsString(),
                    entry.get("description").getAsString(),
                    EntryStatus.valueOf(entry.get("status").getAsString().toUpperCase(Locale.ROOT)),
                    optional(entry, "payload"),
                    optional(entry, "statusReason")));
        }
        return new Summary(
                UUID.fromString(report.get("playerId").getAsString()),
                report.get("playerName").getAsString(),
                report.get("incident").getAsString(),
                report.get("time").getAsString(),
                report.get("trigger").getAsString(),
                report.get("outcome").getAsString(),
                report.get("summary").getAsString(),
                report.get("nextStep").getAsString(),
                entries);
    }

    /**
     * Sets the status of some entries, with an optional reason (the error of a failed restore).
     * Entries not named keep theirs.
     */
    public static void setStatus(Path incident, Map<String, EntryStatus> statuses, Map<String, String> reasons)
            throws IOException {
        for (String file : List.of("quarantine.json", "report.json")) {
            Path path = incident.resolve(file);
            if (!AtomicFiles.exists(path)) {
                continue;
            }
            JsonObject root = json(path);
            JsonArray entries = root.getAsJsonArray("entries");
            for (JsonElement element : entries) {
                JsonObject entry = element.getAsJsonObject();
                String id = entry.get("id").getAsString();
                EntryStatus status = statuses.get(id);
                if (status == null) {
                    continue;
                }
                entry.addProperty("status", status.json());
                if (reasons.containsKey(id)) {
                    entry.addProperty("statusReason", reasons.get(id));
                } else {
                    entry.remove("statusReason");
                }
            }
            AtomicFiles.write(path, (GSON.toJson(root) + "\n").getBytes(StandardCharsets.UTF_8));
        }
    }

    /** The payload of one entry, as {@link IncidentStore#writePayload} wrote it. */
    public static Optional<RestoreMerge.Piece> piece(Path incident, Entry entry) throws IOException {
        if (entry.payload().isEmpty()) {
            return Optional.empty();
        }
        Path file = incident.resolve(entry.payload().get()).normalize();
        if (!file.startsWith(incident.normalize()) || !AtomicFiles.exists(file)) {
            return Optional.empty();
        }
        NbtCompound root = NbtIo.read(file);
        if (!root.contains("data")) {
            return Optional.empty();
        }
        return Optional.of(new RestoreMerge.Piece(
                entry.id(), root.get("data"), root.number("DataVersion").map(Number::intValue)));
    }

    private static JsonObject json(Path file) throws IOException {
        try {
            return JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8))
                    .getAsJsonObject();
        } catch (RuntimeException e) {
            throw new IOException("cannot read " + file + ": " + e.getMessage(), e);
        }
    }

    private static Optional<String> optional(JsonObject object, String key) {
        JsonElement value = object.get(key);
        return value == null || value.isJsonNull() ? Optional.empty() : Optional.of(value.getAsString());
    }

    private static Optional<UUID> parseUuid(String text) {
        try {
            return text.length() == 36 ? Optional.of(UUID.fromString(text)) : Optional.empty();
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
