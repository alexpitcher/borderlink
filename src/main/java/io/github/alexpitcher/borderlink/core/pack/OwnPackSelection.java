package io.github.alexpitcher.borderlink.core.pack;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Decides which of BorderLink's own resource packs belong in a client's selected-pack list. The modpack's options.txt only
 * applies to a fresh instance, so an upgraded instance never learns about packs added later; this offers each pack once and
 * then leaves the player's choice alone. Pure logic, no Minecraft types.
 */
public final class OwnPackSelection {
    public static final List<String> STEMS = List.of("borderlink-announcements", "borderlink-bta-fixes", "borderlink-fleet", "borderlink-gbr", "borderlink-menu", "borderlink-mtr-signs",
            "borderlink-pids", "borderlink-railway", "borderlink-sign-objects", "borderlink-station-ads", "borderlink-totems");

    public record Result(List<String> selected, Set<String> offered, boolean changed) {
    }

    private OwnPackSelection() {
    }

    /** The stem of an own-pack file name such as borderlink-pids-0.1.0.zip, or null for anything else. */
    public static String stemOf(String fileName) {
        for (String stem : STEMS) {
            String prefix = stem + "-";
            if (fileName.startsWith(prefix) && fileName.endsWith(".zip") && fileName.length() > prefix.length() + 4
                    && Character.isDigit(fileName.charAt(prefix.length()))) {
                return stem;
            }
        }
        return null;
    }

    /**
     * @param selected the player's current selected pack ids (such as {@code file/borderlink-pids-0.1.0.zip}), in order
     * @param filesPresent file names in the resourcepacks folder
     * @param alreadyOffered stems offered on an earlier launch
     */
    public static Result apply(List<String> selected, List<String> filesPresent, Set<String> alreadyOffered) {
        List<String> out = new ArrayList<>(selected);
        Set<String> offered = new LinkedHashSet<>(alreadyOffered);
        boolean changed = false;
        for (String file : filesPresent) {
            String stem = stemOf(file);
            if (stem == null) {
                continue;
            }
            String id = "file/" + file;
            if (out.contains(id)) {
                offered.add(stem);
                continue;
            }
            int older = indexOfStem(out, stem);
            if (older >= 0) {
                out.set(older, id);
                offered.add(stem);
                changed = true;
            } else if (!offered.contains(stem)) {
                out.add(id);
                offered.add(stem);
                changed = true;
            }
        }
        if (!offered.equals(alreadyOffered)) {
            changed = true;
        }
        return new Result(out, offered, changed);
    }

    private static int indexOfStem(List<String> selected, String stem) {
        for (int i = 0; i < selected.size(); i++) {
            String id = selected.get(i);
            if (id.startsWith("file/") && stem.equals(stemOf(id.substring(5)))) {
                return i;
            }
        }
        return -1;
    }
}
