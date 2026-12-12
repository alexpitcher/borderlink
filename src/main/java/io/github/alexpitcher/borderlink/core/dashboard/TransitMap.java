package io.github.alexpitcher.borderlink.core.dashboard;

import io.github.alexpitcher.borderlink.core.territory.Rect;
import java.util.List;
import java.util.Locale;

/**
 * A read-only picture of someone else's railway network, as the map layers draw it: stations, routes and rail geometry in
 * world X/Z. It is plain data so the map code does not depend on where the data came from (today: Minecraft Transit Railway;
 * tomorrow, anything that fills these records) and can be tested without a game.
 */
public record TransitMap(long revision, List<Station> stations, List<Route> routes, List<Rail> rails) {

    public static final TransitMap EMPTY = new TransitMap(0, List.of(), List.of(), List.of());

    public TransitMap {
        stations = List.copyOf(stations);
        routes = List.copyOf(routes);
        rails = List.copyOf(rails);
    }

    public boolean isEmpty() { return stations.isEmpty() && routes.isEmpty() && rails.isEmpty(); }

    /** A named station with its rectangle on the ground (MTR stations are rectangular areas). */
    public record Station(long id, String name, int colour, Rect bounds, String dimension) {
        public String shortName() { return Names.first(name); }
    }

    /** A service line: the path it runs, in order, as one polyline per consecutive pair of stops (or one long line). */
    public record Route(long id, String name, int colour, List<Polyline> path, List<Long> stationIds, boolean complete) {
        public Route {
            path = List.copyOf(path);
            stationIds = List.copyOf(stationIds);
        }
        public String shortName() { return Names.first(name); }
    }

    /** A piece of track. */
    public record Rail(Kind kind, Polyline line) {}

    public enum Kind { RAIL, PLATFORM, SIDING }

    /** A chain of points in world X/Z. */
    public record Polyline(double[] xs, double[] zs) {
        public Polyline {
            if (xs.length != zs.length) throw new IllegalArgumentException("xs and zs differ in length");
            xs = xs.clone();
            zs = zs.clone();
        }
        public int size() { return xs.length; }
        public double x(int i) { return xs[i]; }
        public double z(int i) { return zs[i]; }

        /** The smallest box that holds every point (cells of 1 block). */
        public Rect bounds() {
            if (xs.length == 0) return new Rect(0, 0, 0, 0);
            double a = xs[0], b = zs[0], c = xs[0], d = zs[0];
            for (int i = 1; i < xs.length; i++) { a = Math.min(a, xs[i]); c = Math.max(c, xs[i]); b = Math.min(b, zs[i]); d = Math.max(d, zs[i]); }
            return new Rect((int) Math.floor(a), (int) Math.floor(b), (int) Math.floor(c), (int) Math.floor(d));
        }

        /**
         * Drops points that are within {@code tolerance} blocks of the straight line through their neighbours
         * (Ramer-Douglas-Peucker), so a long curve costs a handful of segments instead of hundreds.
         */
        public Polyline simplified(double tolerance) {
            int n = xs.length;
            if (n <= 2 || tolerance <= 0) return this;
            boolean[] keep = new boolean[n];
            keep[0] = keep[n - 1] = true;
            int[] stack = new int[n * 2];
            int sp = 0;
            stack[sp++] = 0; stack[sp++] = n - 1;
            while (sp > 0) {
                int hi = stack[--sp], lo = stack[--sp];
                double worst = -1; int at = -1;
                for (int i = lo + 1; i < hi; i++) {
                    double d = distanceToSegment(xs[i], zs[i], xs[lo], zs[lo], xs[hi], zs[hi]);
                    if (d > worst) { worst = d; at = i; }
                }
                if (at >= 0 && worst > tolerance) {
                    keep[at] = true;
                    stack[sp++] = lo; stack[sp++] = at;
                    stack[sp++] = at; stack[sp++] = hi;
                }
            }
            int count = 0;
            for (boolean k : keep) if (k) count++;
            double[] nx = new double[count], nz = new double[count];
            int j = 0;
            for (int i = 0; i < n; i++) if (keep[i]) { nx[j] = xs[i]; nz[j] = zs[i]; j++; }
            return new Polyline(nx, nz);
        }

        static double distanceToSegment(double px, double pz, double ax, double az, double bx, double bz) {
            double dx = bx - ax, dz = bz - az;
            double len2 = dx * dx + dz * dz;
            double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, ((px - ax) * dx + (pz - az) * dz) / len2));
            double cx = ax + t * dx, cz = az + t * dz;
            return Math.hypot(px - cx, pz - cz);
        }
    }

    /**
     * MTR writes a name in several languages joined with {@code |} ("Central|中央"); a map label wants one of them.
     */
    public static final class Names {
        private Names() {}

        public static String first(String name) {
            if (name == null) return "";
            int bar = name.indexOf('|');
            return (bar < 0 ? name : name.substring(0, bar)).trim();
        }

        /** The segment best matching {@code languageCode} ("en", "fr"...) by position, falling back to the first. */
        public static String forLanguage(String name, List<String> preferred) {
            if (name == null) return "";
            String[] parts = name.split("\\|");
            if (parts.length <= 1) return name.trim();
            for (String p : preferred) {
                String lang = p.toLowerCase(Locale.ROOT);
                for (String part : parts) if (looksLike(part, lang)) return part.trim();
            }
            return parts[0].trim();
        }

        /** Latin-script names count as English/French/German; CJK names as zh/ja/ko. A heuristic, used only to pick a label. */
        private static boolean looksLike(String s, String lang) {
            boolean cjk = false, latin = false;
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c >= 0x2E80) cjk = true;
                else if (Character.isLetter(c)) latin = true;
            }
            switch (lang) {
                case "zh": case "ja": case "ko": return cjk;
                default: return latin && !cjk;
            }
        }
    }
}
