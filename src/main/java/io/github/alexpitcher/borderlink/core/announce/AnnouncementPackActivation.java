package io.github.alexpitcher.borderlink.core.announce;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * One-time client {@code options.txt} upgrade helper for #83 so existing Prism/Forge instances enable both
 * {@code borderlink-announcements-<version>.zip} and {@code CWP Extension - Announcements.zip} when installed in
 * {@code resourcepacks/}, while preserving a player's choice if they subsequently disable either pack.
 */
public final class AnnouncementPackActivation {

    public static final String CWP_PACK_FILENAME = "CWP Extension - Announcements.zip";
    public static final String DEV_BUILTIN_ID = "borderlink_announcements_dev";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private AnnouncementPackActivation() {}

    /**
     * Discovers installed announcement pack entry IDs (for {@code options.txt} {@code resourcePacks}) inside
     * {@code resourcepacksDir}, plus {@link #DEV_BUILTIN_ID} when running from a development workspace.
     */
    public static List<String> discoverTargetEntries(Path resourcepacksDir, boolean includeDevPack) throws IOException {
        List<String> targets = new ArrayList<>();
        if (includeDevPack) {
            targets.add(DEV_BUILTIN_ID);
        }
        if (Files.isDirectory(resourcepacksDir)) {
            List<String> ownZips = new ArrayList<>();
            try (DirectoryStream<Path> ds = Files.newDirectoryStream(resourcepacksDir, "borderlink-announcements-*.zip")) {
                for (Path p : ds) {
                    ownZips.add("file/" + p.getFileName().toString());
                }
            }
            ownZips.sort(String::compareTo);
            targets.addAll(ownZips);

            Path cwp = resourcepacksDir.resolve(CWP_PACK_FILENAME);
            if (Files.isRegularFile(cwp)) {
                targets.add("file/" + CWP_PACK_FILENAME);
            }
        }
        return targets;
    }

    /**
     * Applies one-time activation to {@code optionsTxt} for any pack in {@code targetEntries} not yet recorded in
     * {@code stateJson}. Never re-adds a pack already recorded in {@code stateJson}, so manual opt-outs stick.
     *
     * @return {@code true} if {@code optionsTxt} was created or updated
     */
    public static boolean applyOnce(Path optionsTxt, Path stateJson, List<String> targetEntries) throws IOException {
        if (targetEntries.isEmpty()) {
            return false;
        }
        Set<String> alreadySeeded = readSeeded(stateJson);
        List<String> pending = new ArrayList<>();
        for (String entry : targetEntries) {
            if (!alreadySeeded.contains(entry)) {
                pending.add(entry);
            }
        }
        if (pending.isEmpty()) {
            return false;
        }

        boolean optionsChanged = false;
        if (Files.isRegularFile(optionsTxt)) {
            List<String> lines = Files.readAllLines(optionsTxt, StandardCharsets.UTF_8);
            int rpIdx = -1;
            for (int i = 0; i < lines.size(); i++) {
                if (lines.get(i).startsWith("resourcePacks:")) {
                    rpIdx = i;
                    break;
                }
            }
            if (rpIdx >= 0) {
                List<String> current = parseStringArray(lines.get(rpIdx).substring("resourcePacks:".length()));
                Set<String> merged = new LinkedHashSet<>(current);
                if (merged.isEmpty()) {
                    merged.add("vanilla");
                    merged.add("mod_resources");
                }
                boolean added = false;
                for (String p : pending) {
                    if (merged.add(p)) {
                        added = true;
                    }
                }
                if (added) {
                    lines.set(rpIdx, "resourcePacks:" + toJsonArray(merged));
                    Files.write(optionsTxt, lines, StandardCharsets.UTF_8);
                    optionsChanged = true;
                }
            } else {
                Set<String> merged = new LinkedHashSet<>();
                merged.add("vanilla");
                merged.add("mod_resources");
                merged.addAll(pending);
                List<String> updated = new ArrayList<>(lines);
                updated.add("resourcePacks:" + toJsonArray(merged));
                Files.write(optionsTxt, updated, StandardCharsets.UTF_8);
                optionsChanged = true;
            }
        } else {
            Path parent = optionsTxt.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Set<String> merged = new LinkedHashSet<>();
            merged.add("vanilla");
            merged.add("mod_resources");
            merged.addAll(pending);
            Files.write(optionsTxt, List.of("resourcePacks:" + toJsonArray(merged)), StandardCharsets.UTF_8);
            optionsChanged = true;
        }

        alreadySeeded.addAll(pending);
        writeSeeded(stateJson, alreadySeeded);
        return optionsChanged;
    }

    private static Set<String> readSeeded(Path stateJson) {
        Set<String> out = new LinkedHashSet<>();
        if (!Files.isRegularFile(stateJson)) {
            return out;
        }
        try {
            JsonObject obj = JsonParser.parseString(Files.readString(stateJson, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonArray arr = obj.getAsJsonArray("seeded");
            if (arr != null) {
                for (JsonElement el : arr) {
                    if (el.isJsonPrimitive()) {
                        out.add(el.getAsString());
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private static void writeSeeded(Path stateJson, Set<String> seeded) throws IOException {
        Path parent = stateJson.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        JsonObject obj = new JsonObject();
        JsonArray arr = new JsonArray();
        for (String s : seeded) {
            arr.add(s);
        }
        obj.add("seeded", arr);
        Files.writeString(stateJson, GSON.toJson(obj) + "\n", StandardCharsets.UTF_8);
    }

    static List<String> parseStringArray(String raw) {
        List<String> out = new ArrayList<>();
        try {
            JsonElement parsed = JsonParser.parseString(raw.trim());
            if (parsed.isJsonArray()) {
                for (JsonElement el : parsed.getAsJsonArray()) {
                    if (el.isJsonPrimitive()) {
                        out.add(el.getAsString());
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private static String toJsonArray(Iterable<String> items) {
        JsonArray arr = new JsonArray();
        for (String s : items) {
            arr.add(s);
        }
        return new Gson().toJson(arr);
    }
}
