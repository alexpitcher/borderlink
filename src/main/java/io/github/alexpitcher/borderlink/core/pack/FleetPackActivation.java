package io.github.alexpitcher.borderlink.core.pack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure selection logic for required British / GBR rolling-stock resource packs (#80).
 *
 * <p>Prism's {@code overrides/options.txt} only applies to brand-new instances, and Minecraft 1.20.1 ({@code pack_format == 15})
 * silently drops any pack with {@code pack_format != 15} (such as {@code mtr4_great_british_railways_387_pack_hotfix.zip},
 * {@code pack_format: 6}, or {@code IET Pack v1.0.zip}, {@code pack_format: 22}) unless its {@code file/<zip>} entry is present in
 * <em>both</em> {@code resourcePacks} and {@code incompatibleResourcePacks}.
 *
 * <p>Each pack key is offered at most once per client instance: if a player later switches a pack off, it is not re-added.
 * Versioned {@code borderlink-gbr-<version>.zip} entries upgrade in place when a newer version replaces the previous file.
 */
public final class FleetPackActivation {

    public static final int MC_1_20_1_PACK_FORMAT = 15;
    public static final String OWN_GBR_PREFIX = "borderlink-gbr-";

    /** Pinned third-party GBR and UK intercity/regional train packs that existing instances may lack in options.txt. */
    public static final List<String> PINNED_GBR_ZIPS = List.of(
            "mtr4_great_british_railways_387_pack_hotfix.zip",
            "IET Pack v1.0.zip",
            "British Rail Class 80x Livery Pack [1.0].zip",
            "mtr4_great_western_railway_class_387.zip",
            "class75 5.zip",
            "lert-flirts.zip"
    );

    public record Result(List<String> selected, List<String> incompatible, Set<String> offered, boolean changed) {
        public Result {
            selected = Collections.unmodifiableList(new ArrayList<>(selected));
            incompatible = Collections.unmodifiableList(new ArrayList<>(incompatible));
            offered = Collections.unmodifiableSet(new LinkedHashSet<>(offered));
        }
    }

    private FleetPackActivation() {}

    /** Canonical ledger key for a zip filename inside {@code resourcepacks/}, or {@code null} if not managed here. */
    public static String keyOf(String fileName) {
        if (fileName == null || !fileName.endsWith(".zip")) return null;
        if (fileName.startsWith(OWN_GBR_PREFIX) && fileName.length() > OWN_GBR_PREFIX.length() + 4) {
            return "borderlink-gbr";
        }
        return PINNED_GBR_ZIPS.contains(fileName) ? fileName : null;
    }

    public static Result apply(
            List<String> currentSelected,
            List<String> currentIncompatible,
            Map<String, Integer> diskPackFormats,
            Set<String> alreadyOffered
    ) {
        List<String> selected = new ArrayList<>(currentSelected);
        List<String> incompatible = new ArrayList<>(currentIncompatible);
        Set<String> offered = new LinkedHashSet<>(alreadyOffered);

        String currentOwnZip = diskPackFormats.keySet().stream()
                .filter(n -> "borderlink-gbr".equals(keyOf(n)))
                .sorted()
                .reduce((a, b) -> b)
                .orElse(null);
        if (currentOwnZip != null) {
            String wantedEntry = "file/" + currentOwnZip;
            for (int i = 0; i < selected.size(); i++) {
                String s = selected.get(i);
                if (s.startsWith("file/" + OWN_GBR_PREFIX) && !s.equals(wantedEntry)) {
                    selected.set(i, wantedEntry);
                }
            }
        }

        List<String> sortedDisk = new ArrayList<>(diskPackFormats.keySet());
        Collections.sort(sortedDisk);
        for (String fileName : sortedDisk) {
            String key = keyOf(fileName);
            if (key == null) continue;
            String entry = "file/" + fileName;
            int packFormat = diskPackFormats.getOrDefault(fileName, MC_1_20_1_PACK_FORMAT);
            boolean needsIncompatible = packFormat != MC_1_20_1_PACK_FORMAT;

            if (!offered.contains(key)) {
                if (!selected.contains(entry)) {
                    selected.add(entry);
                }
                offered.add(key);
            }
            if (selected.contains(entry)) {
                if (needsIncompatible && !incompatible.contains(entry)) {
                    incompatible.add(entry);
                } else if (!needsIncompatible) {
                    incompatible.remove(entry);
                }
            }
        }

        boolean changed = !selected.equals(currentSelected)
                || !incompatible.equals(currentIncompatible)
                || !offered.equals(alreadyOffered);
        return new Result(selected, incompatible, offered, changed);
    }
}
