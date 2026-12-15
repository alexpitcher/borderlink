package io.github.alexpitcher.borderlink.core.atlas;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Keeps the blocks texture atlas inside what the GPU allows. Minecraft puts every PNG under textures/block and textures/item in the atlas
 * whether or not a model uses it, and it throws StitcherException (dropping every resource pack) when the sprites do not fit the GPU's
 * maximum texture size. This decides, from sprite sizes and the set of sprites something names, which unreferenced sprites to leave out so
 * the atlas stays under a share of the limit, largest first, and writes the matching atlas filter. Pure logic, no Minecraft types.
 *
 * <p>The share defaults to 88% (set by the caller): a stitcher port fits at 87.8% and 86.1% of a 16384 limit, a real launch at 87.2%, and both fail at 99.0% (docs/audit/atlas-budget-28.md).
 */
public final class AtlasBudget {

    public record Sprite(String id, int width, int height) {
        long area(int mip) {
            return round(width, mip) * round(height, mip);
        }
    }

    public record Plan(long totalArea, long capacity, long trimmedArea, List<Sprite> trimmed, List<Sprite> largestKept) {
        public long remaining() {
            return totalArea - trimmedArea;
        }

        public double share() {
            return (double) remaining() / capacity;
        }

        public double shareBefore() {
            return (double) totalArea / capacity;
        }

        public boolean over(double budget) {
            return remaining() > budget * capacity;
        }
    }

    private AtlasBudget() {}

    /** Size rounded up to a multiple of 2^mip, the stitcher's rule. */
    static long round(int v, int mip) {
        long q = 1L << mip;
        return (v + q - 1) / q * q;
    }

    /**
     * @param sprites every sprite the atlas would hold, at its frame size (the winning copy)
     * @param referenced ids ("namespace:path") that a model, particle file or atlas single names
     * @param maxTextureSize the GPU's maximum texture size
     * @param budget share of maxTextureSize squared to stay under; at or below zero disables trimming
     * @param minSide only sprites whose larger side is at least this may be left out
     */
    public static Plan plan(List<Sprite> sprites, Set<String> referenced, int maxTextureSize, double budget, int minSide, int mip) {
        long capacity = (long) maxTextureSize * maxTextureSize;
        long total = 0;
        for (Sprite s : sprites) total += s.area(mip);
        long target = (long) (budget * capacity);
        List<Sprite> trimmed = new ArrayList<>();
        long trimmedArea = 0;
        if (budget > 0 && total > target) {
            List<Sprite> candidates = new ArrayList<>();
            for (Sprite s : sprites) {
                if (!referenced.contains(s.id()) && Math.max(s.width(), s.height()) >= minSide) candidates.add(s);
            }
            candidates.sort(Comparator.comparingLong((Sprite s) -> s.area(mip)).reversed().thenComparing(Sprite::id));
            for (Sprite s : candidates) {
                if (total - trimmedArea <= target) break;
                trimmed.add(s);
                trimmedArea += s.area(mip);
            }
        }
        Set<String> out = new TreeSet<>();
        trimmed.forEach(s -> out.add(s.id()));
        List<Sprite> kept = new ArrayList<>();
        for (Sprite s : sprites) if (!out.contains(s.id())) kept.add(s);
        kept.sort(Comparator.comparingLong((Sprite s) -> s.area(mip)).reversed().thenComparing(Sprite::id));
        return new Plan(total, capacity, trimmedArea, trimmed, new ArrayList<>(kept.subList(0, Math.min(10, kept.size()))));
    }

    /** An atlases/blocks.json that removes exactly the given sprites: one minecraft:filter per namespace, patterns anchored (Minecraft matches with find()). */
    public static JsonObject filter(List<Sprite> trimmed) {
        Map<String, List<String>> byNs = new TreeMap<>();
        for (Sprite s : trimmed) {
            int colon = s.id().indexOf(':');
            byNs.computeIfAbsent(s.id().substring(0, colon), k -> new ArrayList<>()).add(s.id().substring(colon + 1));
        }
        JsonArray sources = new JsonArray();
        byNs.forEach((ns, paths) -> {
            paths.sort(String::compareTo);
            StringBuilder alt = new StringBuilder();
            for (String p : paths) alt.append(alt.length() == 0 ? "" : "|").append(escape(p));
            JsonObject pattern = new JsonObject();
            pattern.addProperty("namespace", "^" + escape(ns) + "$");
            pattern.addProperty("path", "^(" + alt + ")$");
            JsonObject source = new JsonObject();
            source.addProperty("type", "minecraft:filter");
            source.add("pattern", pattern);
            sources.add(source);
        });
        JsonObject root = new JsonObject();
        root.add("sources", sources);
        return root;
    }

    static String escape(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) {
            if (!(Character.isLetterOrDigit(c) || c == '_' || c == '/')) b.append('\\');
            b.append(c);
        }
        return b.toString();
    }
}
